package org.telegram.messenger.zeus.plugins;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.zeus.ZeusCallMediaController;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.LaunchActivity;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Zeus Pro Python-Syntax Plugin Engine:
 * - Zero built-in plugins by default.
 * - Supports variables, lists, dicts, for/while loops, try/except, user-defined functions,
 *   int/str/len/split/join, per-plugin storage, permissions, rate-limiting, and error logs.
 * - Optional Termux CPython Bridge (# bridge: http://127.0.0.1:8765) for external libraries.
 */
public class ZeusPythonPluginEngine {

    private static final String PREFS_NAME = "zeus_python_plugins";
    private static final String KEY_PLUGINS = "plugins_json";
    private static final int MAX_LOOP_ITERS = 10000;
    private static final long AUTO_REPLY_COOLDOWN_MS = 15000L;

    private static final ConcurrentHashMap<String, Long> replyRateLimiter = new ConcurrentHashMap<>();
    private static final ConcurrentLinkedDeque<String> pluginErrorLogs = new ConcurrentLinkedDeque<>();

    public static class CustomPlugin implements ZeusPlugin {
        public String id;
        public String name;
        public String description;
        public String version;
        public String code;
        public String bridgeUrl;

        @Override public String getId() { return id; }
        @Override public String getName() { return name; }
        @Override public String getDescription() { return description; }
        @Override public String getVersion() { return version; }

        @Override
        public String onOutgoingText(int currentAccount, long dialogId, String text, MessageObject replyToMsg) {
            if (!TextUtils.isEmpty(bridgeUrl)) {
                String res = callBridge(id, bridgeUrl, "on_outgoing_text", currentAccount, dialogId, 0, 0, text, true);
                if (res != null) return res.equals("__CANCEL__") ? null : res;
            }
            ExecResult r = executeHook(id, code, "on_outgoing_text", currentAccount, dialogId, 0, 0, text, true, replyToMsg);
            if (r.cancelled) return null;
            return r.hasReturn ? (r.returnValue != null ? String.valueOf(r.returnValue) : text) : text;
        }

        @Override
        public void onNewMessage(int currentAccount, MessageObject message) {
            if (message == null || message.messageOwner == null) return;
            if (message.messageOwner instanceof TLRPC.TL_messageService) return;
            String text = message.messageText != null ? message.messageText.toString() : "";
            long dialogId = message.getDialogId();
            long senderId = message.getSenderId();
            boolean isOut = message.isOut();
            if (!TextUtils.isEmpty(bridgeUrl)) {
                new Thread(() -> callBridge(id, bridgeUrl, "on_new_message", currentAccount, dialogId, senderId, message.getId(), text, isOut)).start();
                return;
            }
            executeHook(id, code, "on_new_message", currentAccount, dialogId, senderId, message.getId(), text, isOut, message);
        }

        @Override
        public String onMessageSent(int currentAccount, long dialogId, int msgId, String text, MessageObject replyToMsg) {
            if (!TextUtils.isEmpty(bridgeUrl)) {
                new Thread(() -> callBridge(id, bridgeUrl, "on_message_sent", currentAccount, dialogId, 0, msgId, text, true)).start();
                return text;
            }
            ExecResult r = executeHook(id, code, "on_message_sent", currentAccount, dialogId, 0, msgId, text, true, replyToMsg);
            return (r.hasReturn && r.returnValue != null) ? String.valueOf(r.returnValue) : text;
        }
    }

    // --- Persistence & Management ---

    public static List<CustomPlugin> loadAll() {
        List<CustomPlugin> list = new ArrayList<>();
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return list;
        String raw = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_PLUGINS, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                CustomPlugin p = new CustomPlugin();
                p.id = o.optString("id", "py_" + i);
                p.name = o.optString("name", p.id);
                p.description = o.optString("description", "پلاگین پایتون سفارشی");
                p.version = o.optString("version", "1.0");
                p.code = o.optString("code", "");
                p.bridgeUrl = o.optString("bridgeUrl", "");
                list.add(p);
            }
        } catch (Throwable t) {
            logPluginError("system", "loadAll error: " + t.getMessage());
        }
        return list;
    }

    public static void saveAll(List<CustomPlugin> list) {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return;
        JSONArray arr = new JSONArray();
        try {
            for (CustomPlugin p : list) {
                JSONObject o = new JSONObject();
                o.put("id", p.id);
                o.put("name", p.name);
                o.put("description", p.description);
                o.put("version", p.version);
                o.put("code", p.code);
                o.put("bridgeUrl", p.bridgeUrl != null ? p.bridgeUrl : "");
                arr.put(o);
            }
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_PLUGINS, arr.toString()).apply();
        } catch (Throwable t) {
            logPluginError("system", "saveAll error: " + t.getMessage());
        }
    }

    public static CustomPlugin addOrUpdateFromCode(String code) {
        if (code == null || code.trim().isEmpty()) return null;
        CustomPlugin p = parseHeader(code);
        List<CustomPlugin> all = loadAll();
        boolean replaced = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(p.id)) {
                all.set(i, p);
                replaced = true;
                break;
            }
        }
        if (!replaced) all.add(p);
        saveAll(all);
        ZeusPluginManager.getInstance().reloadPlugins();
        return p;
    }

    public static boolean removePlugin(String id) {
        List<CustomPlugin> all = loadAll();
        boolean removed = false;
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).id.equals(id)) {
                all.remove(i);
                removed = true;
            }
        }
        if (removed) {
            saveAll(all);
            ZeusPluginManager.getInstance().reloadPlugins();
        }
        return removed;
    }

    public static CustomPlugin importFromFile(File file) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return addOrUpdateFromCode(sb.toString());
    }

    public static File saveDocsToDownloads() throws Exception {
        File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (!dir.exists()) dir.mkdirs();
        File out = new File(dir, "PLUGINS.md");
        try (FileOutputStream fos = new FileOutputStream(out)) {
            fos.write(getAiDocsText().getBytes(StandardCharsets.UTF_8));
        }
        return out;
    }

    // --- Error Logging & Permissions ---

    public static void logPluginError(String pluginId, String msg) {
        String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        String entry = "[" + ts + "] (" + pluginId + ") " + msg;
        pluginErrorLogs.addFirst(entry);
        while (pluginErrorLogs.size() > 80) {
            pluginErrorLogs.pollLast();
        }
        FileLog.e("ZeusPluginError " + entry);
    }

    public static String getPluginLogsText() {
        if (pluginErrorLogs.isEmpty()) return "هیچ خطایی ثبت نشده است.";
        StringBuilder sb = new StringBuilder();
        for (String s : pluginErrorLogs) {
            sb.append(s).append("\n");
        }
        return sb.toString();
    }

    public static void clearPluginLogs() {
        pluginErrorLogs.clear();
    }

    public static boolean hasPermission(String pluginId, String perm) {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return false;
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean("perm_" + pluginId + "_" + perm, false);
    }

    public static void grantPermission(String pluginId, String perm) {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return;
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean("perm_" + pluginId + "_" + perm, true).apply();
    }

    private static void requirePermission(String pluginId, String perm, String label, Runnable onGranted) {
        if (hasPermission(pluginId, perm)) {
            onGranted.run();
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            BaseFragment frag = LaunchActivity.getSafeLastFragment();
            if (frag == null || frag.getParentActivity() == null) return;
            new AlertDialog.Builder(frag.getParentActivity())
                    .setTitle("درخواست دسترسی پلاگین")
                    .setMessage("پلاگین «" + pluginId + "» درخواست دسترسی «" + label + "» دارد. اجازه می‌دهید؟")
                    .setPositiveButton("اجازه می‌دهم", (d, w) -> {
                        grantPermission(pluginId, perm);
                        onGranted.run();
                    })
                    .setNegativeButton("رد کردن", null)
                    .show();
        });
    }

    private static CustomPlugin parseHeader(String code) {
        CustomPlugin p = new CustomPlugin();
        p.id = "py_" + Math.abs(code.hashCode() % 100000);
        p.name = "Custom Python Plugin";
        p.description = "پلاگین پایتون سفارشی";
        p.version = "1.0";
        p.code = code;
        p.bridgeUrl = "";

        for (String rawLine : code.split("\n")) {
            String line = rawLine.trim();
            if (!line.startsWith("#")) continue;
            String body = line.substring(1).trim();
            int colon = body.indexOf(':');
            if (colon <= 0) continue;
            String k = body.substring(0, colon).trim().toLowerCase();
            String v = body.substring(colon + 1).trim();
            if (v.isEmpty()) continue;
            if ("id".equals(k)) p.id = v.replaceAll("[^a-zA-Z0-9_\\-]", "_");
            else if ("name".equals(k)) p.name = v;
            else if ("description".equals(k) || "desc".equals(k)) p.description = v;
            else if ("version".equals(k)) p.version = v;
            else if ("bridge".equals(k)) p.bridgeUrl = v;
        }
        return p;
    }

    // --- Interpreter Core ---

    private static class ExecResult {
        boolean hasReturn = false;
        boolean cancelled = false;
        Object returnValue = null;
    }

    private static class FuncDef {
        String name;
        List<String> params;
        List<String> bodyLines;
    }

    private static class ExecContext {
        String pluginId;
        int currentAccount;
        long dialogId;
        int msgId;
        MessageObject refMsg;
        Map<String, FuncDef> userFuncs = new HashMap<>();
        int loopCounter = 0;
    }

    private static ExecResult executeHook(
            String pluginId, String code, String funcName,
            int currentAccount, long dialogId, long senderId, int msgId,
            String text, boolean isOut, MessageObject refMsg
    ) {
        ExecResult res = new ExecResult();
        if (TextUtils.isEmpty(code)) return res;

        try {
            String[] lines = code.replace("\r\n", "\n").split("\n");
            ExecContext ctx = new ExecContext();
            ctx.pluginId = pluginId;
            ctx.currentAccount = currentAccount;
            ctx.dialogId = dialogId;
            ctx.msgId = msgId;
            ctx.refMsg = refMsg;

            // Parse all top-level functions
            for (int i = 0; i < lines.length; i++) {
                String t = lines[i].trim();
                if (t.startsWith("def ") && t.contains("(") && t.endsWith("):")) {
                    int indent = countIndent(lines[i]);
                    int openP = t.indexOf('(');
                    int closeP = t.lastIndexOf(')');
                    String fn = t.substring(4, openP).trim();
                    String paramStr = t.substring(openP + 1, closeP).trim();
                    List<String> params = new ArrayList<>();
                    if (!paramStr.isEmpty()) {
                        for (String p : paramStr.split(",")) {
                            String pn = p.trim();
                            if (pn.contains("=")) pn = pn.substring(0, pn.indexOf('=')).trim();
                            params.add(pn);
                        }
                    }
                    List<String> body = new ArrayList<>();
                    for (int j = i + 1; j < lines.length; j++) {
                        String raw = lines[j];
                        if (raw.trim().isEmpty() || raw.trim().startsWith("#")) continue;
                        if (countIndent(raw) <= indent) break;
                        body.add(raw);
                    }
                    FuncDef fd = new FuncDef();
                    fd.name = fn;
                    fd.params = params;
                    fd.bodyLines = body;
                    ctx.userFuncs.put(fn, fd);
                }
            }

            FuncDef target = ctx.userFuncs.get(funcName);
            if (target == null) return res;

            Map<String, Object> vars = new HashMap<>();
            vars.put("text", text != null ? text : "");
            vars.put("dialog_id", dialogId);
            vars.put("sender_id", senderId);
            vars.put("msg_id", (long) msgId);
            vars.put("is_out", isOut);
            vars.put("has_reply", refMsg != null);

            runBlock(ctx, target.bodyLines, 0, target.bodyLines.size(), vars, res);
        } catch (Throwable t) {
            logPluginError(pluginId, funcName + ": " + t.getMessage());
        }
        return res;
    }

    private static int runBlock(ExecContext ctx, List<String> lines, int start, int end, Map<String, Object> vars, ExecResult res) {
        int i = start;
        boolean lastIfTaken = false;
        while (i < end && !res.hasReturn) {
            String raw = lines.get(i);
            String trimmed = raw.trim();
            int indent = countIndent(raw);

            if (trimmed.startsWith("if ") && trimmed.endsWith(":")) {
                String cond = trimmed.substring(3, trimmed.length() - 1).trim();
                int blockEnd = findBlockEnd(lines, i + 1, end, indent);
                lastIfTaken = toBool(evalExpr(ctx, cond, vars));
                if (lastIfTaken) {
                    runBlock(ctx, lines, i + 1, blockEnd, vars, res);
                }
                i = blockEnd;
                continue;
            } else if (trimmed.startsWith("elif ") && trimmed.endsWith(":")) {
                String cond = trimmed.substring(5, trimmed.length() - 1).trim();
                int blockEnd = findBlockEnd(lines, i + 1, end, indent);
                if (!lastIfTaken && toBool(evalExpr(ctx, cond, vars))) {
                    lastIfTaken = true;
                    runBlock(ctx, lines, i + 1, blockEnd, vars, res);
                }
                i = blockEnd;
                continue;
            } else if (trimmed.equals("else:")) {
                int blockEnd = findBlockEnd(lines, i + 1, end, indent);
                if (!lastIfTaken) {
                    runBlock(ctx, lines, i + 1, blockEnd, vars, res);
                }
                lastIfTaken = false;
                i = blockEnd;
                continue;
            } else if (trimmed.startsWith("for ") && trimmed.contains(" in ") && trimmed.endsWith(":")) {
                lastIfTaken = false;
                int inIdx = trimmed.indexOf(" in ");
                String varName = trimmed.substring(4, inIdx).trim();
                String iterExpr = trimmed.substring(inIdx + 4, trimmed.length() - 1).trim();
                int blockEnd = findBlockEnd(lines, i + 1, end, indent);
                Object iterVal = evalExpr(ctx, iterExpr, vars);
                if (iterVal instanceof List) {
                    List<?> lst = (List<?>) iterVal;
                    for (Object item : lst) {
                        if (++ctx.loopCounter > MAX_LOOP_ITERS) throw new RuntimeException("Loop limit exceeded");
                        vars.put(varName, item);
                        runBlock(ctx, lines, i + 1, blockEnd, vars, res);
                        if (res.hasReturn) break;
                    }
                } else if (iterVal instanceof String) {
                    String str = (String) iterVal;
                    for (int k = 0; k < str.length(); k++) {
                        if (++ctx.loopCounter > MAX_LOOP_ITERS) throw new RuntimeException("Loop limit exceeded");
                        vars.put(varName, String.valueOf(str.charAt(k)));
                        runBlock(ctx, lines, i + 1, blockEnd, vars, res);
                        if (res.hasReturn) break;
                    }
                }
                i = blockEnd;
                continue;
            } else if (trimmed.startsWith("while ") && trimmed.endsWith(":")) {
                lastIfTaken = false;
                String cond = trimmed.substring(6, trimmed.length() - 1).trim();
                int blockEnd = findBlockEnd(lines, i + 1, end, indent);
                while (toBool(evalExpr(ctx, cond, vars)) && !res.hasReturn) {
                    if (++ctx.loopCounter > MAX_LOOP_ITERS) throw new RuntimeException("Loop limit exceeded");
                    runBlock(ctx, lines, i + 1, blockEnd, vars, res);
                }
                i = blockEnd;
                continue;
            } else if (trimmed.equals("try:")) {
                lastIfTaken = false;
                int tryEnd = findBlockEnd(lines, i + 1, end, indent);
                int exceptStart = -1;
                int exceptEnd = tryEnd;
                if (tryEnd < end && lines.get(tryEnd).trim().startsWith("except") && lines.get(tryEnd).trim().endsWith(":")) {
                    exceptStart = tryEnd + 1;
                    exceptEnd = findBlockEnd(lines, exceptStart, end, indent);
                }
                try {
                    runBlock(ctx, lines, i + 1, tryEnd, vars, res);
                } catch (Throwable ex) {
                    logPluginError(ctx.pluginId, "caught: " + ex.getMessage());
                    if (exceptStart >= 0) {
                        vars.put("error", ex.getMessage() != null ? ex.getMessage() : "error");
                        runBlock(ctx, lines, exceptStart, exceptEnd, vars, res);
                    }
                }
                i = exceptEnd;
                continue;
            }

            lastIfTaken = false;
            execStatement(ctx, trimmed, vars, res);
            i++;
        }
        return i;
    }

    private static int findBlockEnd(List<String> lines, int start, int end, int parentIndent) {
        int j = start;
        while (j < end) {
            if (countIndent(lines.get(j)) <= parentIndent) break;
            j++;
        }
        return j;
    }

    private static int countIndent(String line) {
        int c = 0;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == ' ') c++;
            else if (ch == '\t') c += 4;
            else break;
        }
        return c;
    }

    @SuppressWarnings("unchecked")
    private static void execStatement(ExecContext ctx, String stmt, Map<String, Object> vars, ExecResult res) {
        if (stmt.startsWith("return")) {
            String expr = stmt.length() > 6 ? stmt.substring(6).trim() : "";
            res.hasReturn = true;
            if (expr.isEmpty() || "None".equals(expr)) {
                res.cancelled = "None".equals(expr);
                res.returnValue = null;
            } else {
                res.returnValue = evalExpr(ctx, expr, vars);
            }
            return;
        }
        if (stmt.contains(".append(") && stmt.endsWith(")")) {
            int idx = stmt.indexOf(".append(");
            Object target = evalExpr(ctx, stmt.substring(0, idx).trim(), vars);
            Object val = evalExpr(ctx, stmt.substring(idx + 8, stmt.length() - 1).trim(), vars);
            if (target instanceof List) {
                ((List<Object>) target).add(val);
            }
            return;
        }
        int eq = findAssignEq(stmt);
        if (eq > 0) {
            String lhs = stmt.substring(0, eq).trim();
            Object rhs = evalExpr(ctx, stmt.substring(eq + 1).trim(), vars);
            if (lhs.endsWith("]") && lhs.contains("[")) {
                int b = lhs.lastIndexOf('[');
                Object col = evalExpr(ctx, lhs.substring(0, b).trim(), vars);
                Object key = evalExpr(ctx, lhs.substring(b + 1, lhs.length() - 1).trim(), vars);
                if (col instanceof Map) {
                    ((Map<Object, Object>) col).put(String.valueOf(key), rhs);
                } else if (col instanceof List && key instanceof Number) {
                    ((List<Object>) col).set(((Number) key).intValue(), rhs);
                }
            } else {
                vars.put(lhs, rhs);
            }
            return;
        }
        evalExpr(ctx, stmt, vars);
    }

    private static int findAssignEq(String s) {
        boolean inQ = false;
        char qChar = 0;
        int paren = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inQ) {
                if (c == qChar) inQ = false;
                continue;
            }
            if (c == '"' || c == '\'') { inQ = true; qChar = c; }
            else if (c == '(' || c == '[') paren++;
            else if (c == ')' || c == ']') paren--;
            else if (c == '=' && paren == 0) {
                if (i + 1 < s.length() && s.charAt(i + 1) == '=') return -1;
                if (i > 0 && (s.charAt(i - 1) == '!' || s.charAt(i - 1) == '<' || s.charAt(i - 1) == '>')) return -1;
                return i;
            }
        }
        return -1;
    }

    // --- Expression Evaluator ---

    private static Object evalExpr(ExecContext ctx, String expr, Map<String, Object> vars) {
        if (expr == null) return "";
        expr = expr.trim();
        if (expr.isEmpty() || "None".equals(expr)) return null;
        if ("True".equals(expr)) return Boolean.TRUE;
        if ("False".equals(expr)) return Boolean.FALSE;

        // Logical operators (outside quotes/parens)
        int orIdx = findOpOutside(expr, " or ");
        if (orIdx > 0) {
            return toBool(evalExpr(ctx, expr.substring(0, orIdx), vars)) || toBool(evalExpr(ctx, expr.substring(orIdx + 4), vars));
        }
        int andIdx = findOpOutside(expr, " and ");
        if (andIdx > 0) {
            return toBool(evalExpr(ctx, expr.substring(0, andIdx), vars)) && toBool(evalExpr(ctx, expr.substring(andIdx + 5), vars));
        }
        if (expr.startsWith("not ")) {
            return !toBool(evalExpr(ctx, expr.substring(4), vars));
        }

        // Comparisons
        String[] cmpOps = {" not in ", " in ", "==", "!=", ">=", "<=", ">", "<"};
        for (String op : cmpOps) {
            int idx = findOpOutside(expr, op);
            if (idx > 0) {
                Object l = evalExpr(ctx, expr.substring(0, idx), vars);
                Object r = evalExpr(ctx, expr.substring(idx + op.length()), vars);
                return evalCompare(op, l, r);
            }
        }

        // + concatenation / addition
        List<String> plusParts = splitTopLevel(expr, '+');
        if (plusParts.size() > 1) {
            Object first = evalExpr(ctx, plusParts.get(0), vars);
            boolean allNum = first instanceof Number;
            long sum = allNum ? ((Number) first).longValue() : 0;
            StringBuilder sb = new StringBuilder(first != null ? String.valueOf(first) : "");
            for (int k = 1; k < plusParts.size(); k++) {
                Object v = evalExpr(ctx, plusParts.get(k), vars);
                if (allNum && v instanceof Number) {
                    sum += ((Number) v).longValue();
                } else {
                    allNum = false;
                }
                sb.append(v != null ? String.valueOf(v) : "");
            }
            return allNum ? sum : sb.toString();
        }

        // List literal [...]
        if (expr.startsWith("[") && expr.endsWith("]")) {
            List<Object> list = new ArrayList<>();
            String inner = expr.substring(1, expr.length() - 1).trim();
            if (!inner.isEmpty()) {
                for (String item : splitTopLevel(inner, ',')) {
                    list.add(evalExpr(ctx, item, vars));
                }
            }
            return list;
        }

        // Dict literal {...}
        if (expr.startsWith("{") && expr.endsWith("}")) {
            Map<String, Object> map = new LinkedHashMap<>();
            String inner = expr.substring(1, expr.length() - 1).trim();
            if (!inner.isEmpty()) {
                for (String entry : splitTopLevel(inner, ',')) {
                    int colon = findOpOutside(entry, ":");
                    if (colon > 0) {
                        String k = String.valueOf(evalExpr(ctx, entry.substring(0, colon), vars));
                        Object v = evalExpr(ctx, entry.substring(colon + 1), vars);
                        map.put(k, v);
                    }
                }
            }
            return map;
        }

        // Strings & f-strings
        if (expr.startsWith("f\"") && expr.endsWith("\"") && expr.length() >= 3) {
            return formatTemplate(expr.substring(2, expr.length() - 1), vars);
        }
        if (expr.startsWith("f'") && expr.endsWith("'") && expr.length() >= 3) {
            return formatTemplate(expr.substring(2, expr.length() - 1), vars);
        }
        if ((expr.startsWith("\"") && expr.endsWith("\"")) || (expr.startsWith("'") && expr.endsWith("'"))) {
            return expr.substring(1, expr.length() - 1).replace("\\n", "\n");
        }

        // Numeric literal
        try {
            return Long.parseLong(expr);
        } catch (NumberFormatException ignored) {}

        // Function calls
        if (expr.endsWith(")") && expr.contains("(")) {
            int openP = expr.indexOf('(');
            String target = expr.substring(0, openP).trim();
            String argStr = expr.substring(openP + 1, expr.length() - 1);
            List<String> argExprs = argStr.trim().isEmpty() ? new ArrayList<>() : splitTopLevel(argStr, ',');
            List<Object> args = new ArrayList<>();
            for (String a : argExprs) args.add(evalExpr(ctx, a, vars));

            // Method call on object
            int dot = target.lastIndexOf('.');
            if (dot > 0) {
                Object obj = evalExpr(ctx, target.substring(0, dot), vars);
                String method = target.substring(dot + 1);
                return invokeMethod(obj, method, args);
            }
            return invokeBuiltinOrUserFunc(ctx, target, args);
        }

        // Indexing / slicing x[a] or x[a:b]
        if (expr.endsWith("]") && expr.contains("[")) {
            int b = expr.lastIndexOf('[');
            Object base = evalExpr(ctx, expr.substring(0, b), vars);
            String inside = expr.substring(b + 1, expr.length() - 1).trim();
            if (inside.contains(":") && base instanceof String) {
                String str = (String) base;
                String[] sp = inside.split(":", 2);
                int sIdx = sp[0].trim().isEmpty() ? 0 : (int) toLong(evalExpr(ctx, sp[0], vars));
                int eIdx = sp[1].trim().isEmpty() ? str.length() : Math.min(str.length(), (int) toLong(evalExpr(ctx, sp[1], vars)));
                if (sIdx < 0) sIdx = 0;
                return eIdx < sIdx ? "" : str.substring(sIdx, eIdx);
            } else {
                Object key = evalExpr(ctx, inside, vars);
                if (base instanceof List && key instanceof Number) {
                    int idx = ((Number) key).intValue();
                    List<?> lst = (List<?>) base;
                    return (idx >= 0 && idx < lst.size()) ? lst.get(idx) : null;
                } else if (base instanceof Map) {
                    return ((Map<?, ?>) base).get(String.valueOf(key));
                }
            }
        }

        if (vars.containsKey(expr)) {
            return vars.get(expr);
        }
        return expr;
    }

    private static Object invokeMethod(Object obj, String method, List<Object> args) {
        String s = obj != null ? String.valueOf(obj) : "";
        switch (method) {
            case "strip": return s.trim();
            case "lower": return s.toLowerCase();
            case "upper": return s.toUpperCase();
            case "startswith": return !args.isEmpty() && s.startsWith(String.valueOf(args.get(0)));
            case "endswith": return !args.isEmpty() && s.endsWith(String.valueOf(args.get(0)));
            case "replace":
                return args.size() >= 2 ? s.replace(String.valueOf(args.get(0)), String.valueOf(args.get(1))) : s;
            case "split": {
                String sep = args.isEmpty() ? "\\s+" : java.util.regex.Pattern.quote(String.valueOf(args.get(0)));
                String[] parts = s.trim().isEmpty() ? new String[0] : s.split(sep);
                List<Object> list = new ArrayList<>();
                for (String p : parts) list.add(p);
                return list;
            }
            case "join": {
                if (args.isEmpty() || !(args.get(0) instanceof List)) return "";
                List<?> lst = (List<?>) args.get(0);
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < lst.size(); i++) {
                    if (i > 0) sb.append(s);
                    sb.append(lst.get(i));
                }
                return sb.toString();
            }
        }
        return null;
    }

    private static Object invokeBuiltinOrUserFunc(ExecContext ctx, String name, List<Object> args) {
        // User-defined helper function
        if (ctx.userFuncs.containsKey(name)) {
            FuncDef fd = ctx.userFuncs.get(name);
            Map<String, Object> local = new HashMap<>();
            for (int i = 0; i < fd.params.size(); i++) {
                local.put(fd.params.get(i), i < args.size() ? args.get(i) : null);
            }
            ExecResult sub = new ExecResult();
            runBlock(ctx, fd.bodyLines, 0, fd.bodyLines.size(), local, sub);
            return sub.returnValue;
        }

        switch (name) {
            case "len": {
                if (args.isEmpty() || args.get(0) == null) return 0L;
                Object o = args.get(0);
                if (o instanceof List) return (long) ((List<?>) o).size();
                if (o instanceof Map) return (long) ((Map<?, ?>) o).size();
                return (long) String.valueOf(o).length();
            }
            case "int":
                return args.isEmpty() ? 0L : toLong(args.get(0));
            case "str":
                return args.isEmpty() || args.get(0) == null ? "" : String.valueOf(args.get(0));
            case "range": {
                long start = args.size() >= 2 ? toLong(args.get(0)) : 0;
                long end = args.size() >= 2 ? toLong(args.get(1)) : (args.isEmpty() ? 0 : toLong(args.get(0)));
                List<Object> r = new ArrayList<>();
                for (long k = start; k < end && r.size() < MAX_LOOP_ITERS; k++) r.add(k);
                return r;
            }
            case "send":
                if (!args.isEmpty()) ZeusPluginManager.sendText(ctx.currentAccount, ctx.dialogId, String.valueOf(args.get(0)));
                return null;
            case "reply": {
                if (!args.isEmpty()) {
                    long now = System.currentTimeMillis();
                    String rk = ctx.pluginId + "_" + ctx.dialogId;
                    Long prev = replyRateLimiter.get(rk);
                    if (prev != null && (now - prev) < AUTO_REPLY_COOLDOWN_MS) return null;
                    replyRateLimiter.put(rk, now);
                    ZeusPluginManager.sendReply(ctx.currentAccount, ctx.dialogId, ctx.refMsg, String.valueOf(args.get(0)));
                }
                return null;
            }
            case "edit_msg":
                if (!args.isEmpty() && ctx.msgId > 0) {
                    ZeusPluginManager.editMessageText(ctx.currentAccount, ctx.dialogId, ctx.msgId, String.valueOf(args.get(0)));
                }
                return null;
            case "delete_msg":
                if (ctx.msgId > 0) {
                    ZeusPluginManager.scheduleDeleteMessage(ctx.currentAccount, ctx.dialogId, ctx.msgId, 0L);
                }
                return null;
            case "delete_msg_after":
                if (!args.isEmpty() && ctx.msgId > 0) {
                    ZeusPluginManager.scheduleDeleteMessage(ctx.currentAccount, ctx.dialogId, ctx.msgId, Math.max(0L, toLong(args.get(0))));
                }
                return null;
            case "delete_last": {
                int count = args.isEmpty() ? 10 : (int) toLong(args.get(0));
                boolean onlyMine = args.size() < 2 || toBool(args.get(1));
                confirmAndDeleteLast(ctx.pluginId, ctx.currentAccount, ctx.dialogId, count, onlyMine);
                return null;
            }
            case "mark_read": {
                MessagesController mc = MessagesController.getInstance(ctx.currentAccount);
                TLRPC.Dialog d = mc.getDialog(ctx.dialogId);
                if (d != null && d.top_message > 0) {
                    mc.markDialogAsRead(ctx.dialogId, d.top_message, d.top_message, 0, false, 0, 0, true, 0);
                }
                return null;
            }
            case "get_chat_info": {
                Map<String, Object> info = new LinkedHashMap<>();
                info.put("id", ctx.dialogId);
                info.put("title", getChatTitle(ctx.currentAccount, ctx.dialogId));
                info.put("type", ctx.dialogId > 0 ? "private" : "group_or_channel");
                return info;
            }
            case "send_file":
            case "send_photo": {
                if (!args.isEmpty()) {
                    String path = String.valueOf(args.get(0));
                    requirePermission(ctx.pluginId, "files", "خواندن و ارسال فایل از حافظه", () -> {
                        File f = new File(path);
                        if (!f.exists()) {
                            ZeusPluginManager.showToast("فایل پیدا نشد: " + path);
                            return;
                        }
                        SendMessagesHelper.prepareSendingDocument(
                                org.telegram.messenger.AccountInstance.getInstance(ctx.currentAccount),
                                path, path, null, f.getName(), null, ctx.dialogId,
                                null, null, null, null, null, true, 0, null, null, false
                        );
                    });
                }
                return null;
            }
            case "http_get": {
                if (args.isEmpty()) return "";
                String u = String.valueOf(args.get(0));
                if (!hasPermission(ctx.pluginId, "network")) {
                    requirePermission(ctx.pluginId, "network", "اتصال به اینترنت (HTTP)", () -> {});
                    return "";
                }
                return doHttp(u, "GET", null);
            }
            case "http_post": {
                if (args.size() < 2) return "";
                String u = String.valueOf(args.get(0));
                String body = String.valueOf(args.get(1));
                if (!hasPermission(ctx.pluginId, "network")) {
                    requirePermission(ctx.pluginId, "network", "اتصال به اینترنت (HTTP)", () -> {});
                    return "";
                }
                return doHttp(u, "POST", body);
            }
            case "save_pref":
                if (args.size() >= 2) {
                    ZeusPluginManager.getInstance().putPrefString(ctx.pluginId, String.valueOf(args.get(0)), String.valueOf(args.get(1)));
                }
                return null;
            case "get_pref":
                if (!args.isEmpty()) {
                    String def = args.size() >= 2 ? String.valueOf(args.get(1)) : "";
                    return ZeusPluginManager.getInstance().getPrefString(ctx.pluginId, String.valueOf(args.get(0)), def);
                }
                return "";
            case "toast":
                if (!args.isEmpty()) ZeusPluginManager.showToast(String.valueOf(args.get(0)));
                return null;
            case "dialog":
                if (args.size() >= 2) {
                    String t = String.valueOf(args.get(0));
                    String m = String.valueOf(args.get(1));
                    AndroidUtilities.runOnUIThread(() -> {
                        BaseFragment frag = LaunchActivity.getSafeLastFragment();
                        if (frag != null && frag.getParentActivity() != null) {
                            new AlertDialog.Builder(frag.getParentActivity()).setTitle(t).setMessage(m).setPositiveButton("باشه", null).show();
                        }
                    });
                }
                return null;
            case "stop_call_media":
                ZeusCallMediaController.stop();
                return null;
        }
        return null;
    }

    // --- Safe Batched Delete with Confirmation + FLOOD_WAIT ---

    private static String getChatTitle(int account, long dialogId) {
        MessagesController mc = MessagesController.getInstance(account);
        if (dialogId > 0) {
            if (dialogId == UserConfig.getInstance(account).getClientUserId()) return "Saved Messages";
            TLRPC.User u = mc.getUser(dialogId);
            return u != null ? ((u.first_name != null ? u.first_name : "") + " " + (u.last_name != null ? u.last_name : "")).trim() : String.valueOf(dialogId);
        } else {
            TLRPC.Chat c = mc.getChat(-dialogId);
            return c != null && c.title != null ? c.title : String.valueOf(dialogId);
        }
    }

    private static void confirmAndDeleteLast(String pluginId, int account, long dialogId, int count, boolean onlyMine) {
        if (count <= 0) return;
        int safeCount = Math.min(count, 2000);
        requirePermission(pluginId, "delete", "حذف پیام‌ها", () -> AndroidUtilities.runOnUIThread(() -> {
            BaseFragment frag = LaunchActivity.getSafeLastFragment();
            if (frag == null || frag.getParentActivity() == null) return;
            String title = getChatTitle(account, dialogId);
            new AlertDialog.Builder(frag.getParentActivity())
                    .setTitle("تأیید حذف پیام‌ها")
                    .setMessage("آیا مطمئن هستید که می‌خواهید " + safeCount + " پیام " + (onlyMine ? "خودتان" : "اخیر") + " را در «" + title + "» برای همه حذف کنید؟")
                    .setPositiveButton("حذف برای همه", (d, w) -> {
                        BulletinFactory.of(frag).createSuccessBulletin("در حال حذف " + safeCount + " پیام...").show();
                        fetchAndDeleteBatch(account, dialogId, safeCount, 0, onlyMine);
                    })
                    .setNegativeButton("لغو", null)
                    .show();
        }));
    }

    private static void fetchAndDeleteBatch(int account, long dialogId, int remaining, int offsetId, boolean onlyMine) {
        if (remaining <= 0) {
            ZeusPluginManager.showToast("عملیات حذف تکمیل شد");
            return;
        }
        TLRPC.InputPeer peer = MessagesController.getInstance(account).getInputPeer(dialogId);
        if (peer == null) return;

        TLRPC.TL_messages_getHistory req = new TLRPC.TL_messages_getHistory();
        req.peer = peer;
        req.limit = 100; // Telegram max batch size = 100
        req.offset_id = offsetId;

        ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> {
            if (error != null) {
                long waitMs = parseFloodWaitMs(error.text, 500);
                AndroidUtilities.runOnUIThread(() -> fetchAndDeleteBatch(account, dialogId, remaining, offsetId, onlyMine), waitMs);
                return;
            }
            if (!(response instanceof TLRPC.messages_Messages)) return;
            TLRPC.messages_Messages msgs = (TLRPC.messages_Messages) response;
            if (msgs.messages == null || msgs.messages.isEmpty()) {
                ZeusPluginManager.showToast("عملیات حذف تکمیل شد");
                return;
            }
            ArrayList<Integer> batchIds = new ArrayList<>();
            int minId = Integer.MAX_VALUE;
            int left = remaining;
            for (TLRPC.Message m : msgs.messages) {
                if (m.id < minId) minId = m.id;
                if ((!onlyMine || m.out) && left > 0) {
                    batchIds.add(m.id);
                    left--;
                }
            }
            if (!batchIds.isEmpty()) {
                AndroidUtilities.runOnUIThread(() ->
                        MessagesController.getInstance(account).deleteMessages(batchIds, null, null, dialogId, 0, true, 0)
                );
            }
            if (left > 0 && msgs.messages.size() >= 100 && minId > 1 && minId != Integer.MAX_VALUE) {
                final int nextLeft = left;
                final int nextOffset = minId;
                AndroidUtilities.runOnUIThread(() -> fetchAndDeleteBatch(account, dialogId, nextLeft, nextOffset, onlyMine), 450);
            } else {
                ZeusPluginManager.showToast("حذف پیام‌ها با موفقیت انجام شد");
            }
        });
    }

    private static long parseFloodWaitMs(String errText, long defMs) {
        if (errText != null && errText.startsWith("FLOOD_WAIT_")) {
            try {
                int sec = Integer.parseInt(errText.substring("FLOOD_WAIT_".length()).trim());
                return Math.min(60000L, (sec + 1) * 1000L);
            } catch (Throwable ignored) {}
        }
        return defMs;
    }

    private static String doHttp(String urlStr, String method, String jsonBody) {
        try {
            URL url = new URL(urlStr);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            if ("POST".equals(method) && jsonBody != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
                }
            }
            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            conn.disconnect();
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static boolean evalCompare(String op, Object l, Object r) {
        String ls = l != null ? String.valueOf(l) : "";
        String rs = r != null ? String.valueOf(r) : "";
        switch (op) {
            case " in ": return rs.contains(ls);
            case " not in ": return !rs.contains(ls);
            case "==": return ls.equals(rs);
            case "!=": return !ls.equals(rs);
            case ">": return toLong(l) > toLong(r);
            case "<": return toLong(l) < toLong(r);
            case ">=": return toLong(l) >= toLong(r);
            case "<=": return toLong(l) <= toLong(r);
        }
        return false;
    }

    private static boolean toBool(Object o) {
        if (o == null) return false;
        if (o instanceof Boolean) return (Boolean) o;
        if (o instanceof Number) return ((Number) o).longValue() != 0;
        if (o instanceof List) return !((List<?>) o).isEmpty();
        String s = String.valueOf(o);
        return !s.isEmpty() && !"False".equalsIgnoreCase(s) && !"0".equals(s);
    }

    private static long toLong(Object o) {
        if (o instanceof Number) return ((Number) o).longValue();
        try { return Long.parseLong(String.valueOf(o).trim()); }
        catch (Throwable t) { return 0L; }
    }

    private static int findOpOutside(String s, String op) {
        boolean inQ = false;
        char qChar = 0;
        int paren = 0;
        for (int i = 0; i <= s.length() - op.length(); i++) {
            char c = s.charAt(i);
            if (inQ) { if (c == qChar) inQ = false; continue; }
            if (c == '"' || c == '\'') { inQ = true; qChar = c; }
            else if (c == '(' || c == '[') paren++;
            else if (c == ')' || c == ']') paren--;
            else if (paren == 0 && s.startsWith(op, i)) return i;
        }
        return -1;
    }

    private static List<String> splitTopLevel(String s, char sep) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQ = false;
        char qChar = 0;
        int paren = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inQ) {
                cur.append(c);
                if (c == qChar) inQ = false;
                continue;
            }
            if (c == '"' || c == '\'') { inQ = true; qChar = c; cur.append(c); }
            else if (c == '(' || c == '[' || c == '{') { paren++; cur.append(c); }
            else if (c == ')' || c == ']' || c == '}') { paren--; cur.append(c); }
            else if (c == sep && paren == 0) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        if (cur.length() > 0) out.add(cur.toString().trim());
        return out;
    }

    private static String formatTemplate(String tpl, Map<String, Object> vars) {
        String out = tpl.replace("\\n", "\n");
        for (Map.Entry<String, Object> e : vars.entrySet()) {
            out = out.replace("{" + e.getKey() + "}", e.getValue() != null ? String.valueOf(e.getValue()) : "");
        }
        return out;
    }

    private static String callBridge(String pluginId, String bridgeUrl, String event, int account, long dialogId, long senderId, int msgId, String text, boolean isOut) {
        try {
            URL url = new URL(bridgeUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(2500);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            JSONObject payload = new JSONObject();
            payload.put("event", event);
            payload.put("account", account);
            payload.put("dialog_id", dialogId);
            payload.put("sender_id", senderId);
            payload.put("msg_id", msgId);
            payload.put("text", text != null ? text : "");
            payload.put("is_out", isOut);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (conn.getResponseCode() == 200) {
                BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                JSONObject resp = new JSONObject(sb.toString());
                if (resp.optBoolean("cancel", false)) return "__CANCEL__";
                if (resp.has("text")) return resp.optString("text");
            }
            conn.disconnect();
        } catch (Throwable t) {
            logPluginError(pluginId, "bridge error: " + t.getMessage());
        }
        return null;
    }

    public static String getAiDocsText() {
        return "# Zeus Messenger Plugin System — Master Reference (EN / FA)\n"
                + "See `docs/PLUGINS.md` in the repository for the full bilingual guide.\n\n"
                + "## Header\n"
                + "`# id: my_id`, `# name: Name`, `# description: Desc`, `# version: 1.0`, optional `# bridge: http://127.0.0.1:8765`\n\n"
                + "## Hooks\n"
                + "- `def on_outgoing_text(text, dialog_id):` (return str, or `None` to cancel sending)\n"
                + "- `def on_new_message(text, sender_id, dialog_id, is_out):`\n"
                + "- `def on_message_sent(text, msg_id, dialog_id):`\n\n"
                + "## Supported Language Features\n"
                + "- Variables, lists `[...]`, `.append()`, dicts `{...}`, indexing `x[i]`, slicing `text[a:b]`\n"
                + "- `if/elif/else`, `for x in ...:`, `for i in range(n):`, `while ...:`, `try: ... except: ...`, user `def fn(...):`\n"
                + "- `len()`, `int()`, `str()`, `.strip()`, `.lower()`, `.upper()`, `.split()`, `.join()`, `.replace()`, `.startswith()`, `.endswith()`, f-strings\n\n"
                + "## Built-in Functions\n"
                + "- `send(text)`, `reply(text)` (rate-limited 15s), `edit_msg(text)`, `delete_msg()`, `delete_msg_after(ms)`\n"
                + "- `delete_last(count, only_mine=True)` (confirmation dialog + 100/batch + FLOOD_WAIT)\n"
                + "- `mark_read()`, `get_chat_info()`, `send_file(path)`, `send_photo(path)`\n"
                + "- `http_get(url)`, `http_post(url, json_str)`\n"
                + "- `save_pref(k, v)`, `get_pref(k, def)`, `toast(msg)`, `dialog(title, msg)`, `stop_call_media()`\n\n"
                + "## Acceptance Example (.del N)\n"
                + "```python\n"
                + "# id: del_cmd\n"
                + "# name: حذف دسته‌ای (.del)\n"
                + "# description: حذف N پیام آخر خودتان با دستور .del 200\n"
                + "# version: 1.0\n\n"
                + "def on_outgoing_text(text, dialog_id):\n"
                + "    t = text.strip()\n"
                + "    if t.lower().startswith(\".del \"):\n"
                + "        n = int(t[5:])\n"
                + "        if n > 0:\n"
                + "            delete_last(n, True)\n"
                + "        return None\n"
                + "    return text\n"
                + "```\n";
    }
}
