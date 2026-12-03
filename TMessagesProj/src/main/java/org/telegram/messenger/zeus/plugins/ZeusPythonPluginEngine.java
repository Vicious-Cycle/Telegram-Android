package org.telegram.messenger.zeus.plugins;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.zeus.ZeusCallMediaController;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Dynamic Python-syntax Plugin Engine for Zeus Messenger.
 * Starts with 0 plugins by default; users can add/import .py scripts or paste AI-generated code.
 */
public class ZeusPythonPluginEngine {

    private static final String PREFS_NAME = "zeus_python_plugins";
    private static final String KEY_PLUGINS = "plugins_json";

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
                String res = callBridge(bridgeUrl, "on_outgoing_text", currentAccount, dialogId, 0, 0, text, false);
                if (res != null) return res.equals("__CANCEL__") ? null : res;
            }
            ExecResult r = executeHook(code, "on_outgoing_text", currentAccount, dialogId, 0, 0, text, true, replyToMsg);
            if (r.cancelled) return null;
            return r.hasReturn ? r.returnValue : text;
        }

        @Override
        public void onNewMessage(int currentAccount, MessageObject message) {
            if (message == null) return;
            String text = message.messageText != null ? message.messageText.toString() : "";
            long dialogId = message.getDialogId();
            long senderId = message.getSenderId();
            boolean isOut = message.isOut();
            if (!TextUtils.isEmpty(bridgeUrl)) {
                new Thread(() -> callBridge(bridgeUrl, "on_new_message", currentAccount, dialogId, senderId, message.getId(), text, isOut)).start();
                return;
            }
            executeHook(code, "on_new_message", currentAccount, dialogId, senderId, message.getId(), text, isOut, message);
        }

        @Override
        public String onMessageSent(int currentAccount, long dialogId, int msgId, String text, MessageObject replyToMsg) {
            if (!TextUtils.isEmpty(bridgeUrl)) {
                new Thread(() -> callBridge(bridgeUrl, "on_message_sent", currentAccount, dialogId, 0, msgId, text, true)).start();
                return text;
            }
            ExecResult r = executeHook(code, "on_message_sent", currentAccount, dialogId, 0, msgId, text, true, replyToMsg);
            return r.hasReturn && r.returnValue != null ? r.returnValue : text;
        }
    }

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
            FileLog.e(t);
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
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_PLUGINS, arr.toString())
                    .apply();
        } catch (Throwable t) {
            FileLog.e(t);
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
        if (!replaced) {
            all.add(p);
        }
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
        File out = new File(dir, "ZEUS_PYTHON_PLUGIN_GUIDE.md");
        try (FileOutputStream fos = new FileOutputStream(out)) {
            fos.write(getAiDocsText().getBytes(StandardCharsets.UTF_8));
        }
        return out;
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

    // --- Lightweight Python-syntax interpreter ---

    private static class ExecResult {
        boolean hasReturn = false;
        boolean cancelled = false;
        String returnValue = null;
    }

    private static ExecResult executeHook(
            String code,
            String funcName,
            int currentAccount,
            long dialogId,
            long senderId,
            int msgId,
            String text,
            boolean isOut,
            MessageObject refMsg
    ) {
        ExecResult res = new ExecResult();
        if (TextUtils.isEmpty(code)) return res;

        String[] lines = code.replace("\r\n", "\n").split("\n");
        int funcStart = -1;
        int funcIndent = 0;
        for (int i = 0; i < lines.length; i++) {
            String t = lines[i].trim();
            if (t.startsWith("def " + funcName + "(")) {
                funcStart = i + 1;
                funcIndent = countIndent(lines[i]);
                break;
            }
        }
        if (funcStart < 0) return res;

        Map<String, String> vars = new HashMap<>();
        vars.put("text", text != null ? text : "");
        vars.put("dialog_id", String.valueOf(dialogId));
        vars.put("sender_id", String.valueOf(senderId));
        vars.put("msg_id", String.valueOf(msgId));
        vars.put("is_out", isOut ? "True" : "False");

        List<String> blockLines = new ArrayList<>();
        for (int i = funcStart; i < lines.length; i++) {
            String raw = lines[i];
            if (raw.trim().isEmpty() || raw.trim().startsWith("#")) continue;
            if (countIndent(raw) <= funcIndent) break;
            blockLines.add(raw);
        }

        runBlock(blockLines, 0, blockLines.size(), vars, res, currentAccount, dialogId, msgId, refMsg);
        return res;
    }

    private static int runBlock(
            List<String> lines, int start, int end,
            Map<String, String> vars, ExecResult res,
            int currentAccount, long dialogId, int msgId, MessageObject refMsg
    ) {
        int i = start;
        boolean lastIfTaken = false;
        while (i < end && !res.hasReturn) {
            String raw = lines.get(i);
            String trimmed = raw.trim();
            int indent = countIndent(raw);

            if (trimmed.startsWith("if ") && trimmed.endsWith(":")) {
                String cond = trimmed.substring(3, trimmed.length() - 1).trim();
                int blockEnd = findBlockEnd(lines, i + 1, end, indent);
                lastIfTaken = evalCondition(cond, vars);
                if (lastIfTaken) {
                    runBlock(lines, i + 1, blockEnd, vars, res, currentAccount, dialogId, msgId, refMsg);
                }
                i = blockEnd;
                continue;
            } else if (trimmed.startsWith("elif ") && trimmed.endsWith(":")) {
                String cond = trimmed.substring(5, trimmed.length() - 1).trim();
                int blockEnd = findBlockEnd(lines, i + 1, end, indent);
                if (!lastIfTaken && evalCondition(cond, vars)) {
                    lastIfTaken = true;
                    runBlock(lines, i + 1, blockEnd, vars, res, currentAccount, dialogId, msgId, refMsg);
                }
                i = blockEnd;
                continue;
            } else if (trimmed.equals("else:")) {
                int blockEnd = findBlockEnd(lines, i + 1, end, indent);
                if (!lastIfTaken) {
                    runBlock(lines, i + 1, blockEnd, vars, res, currentAccount, dialogId, msgId, refMsg);
                }
                lastIfTaken = false;
                i = blockEnd;
                continue;
            }

            lastIfTaken = false;
            execStatement(trimmed, vars, res, currentAccount, dialogId, msgId, refMsg);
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

    private static void execStatement(
            String stmt, Map<String, String> vars, ExecResult res,
            int currentAccount, long dialogId, int msgId, MessageObject refMsg
    ) {
        if (stmt.startsWith("return")) {
            String expr = stmt.length() > 6 ? stmt.substring(6).trim() : "";
            res.hasReturn = true;
            if (expr.isEmpty() || "None".equals(expr)) {
                res.cancelled = "None".equals(expr);
                res.returnValue = null;
            } else {
                res.returnValue = evalExpr(expr, vars);
            }
            return;
        }
        if (stmt.startsWith("send(") && stmt.endsWith(")")) {
            String arg = evalExpr(stmt.substring(5, stmt.length() - 1).trim(), vars);
            ZeusPluginManager.sendText(currentAccount, dialogId, arg);
            return;
        }
        if (stmt.startsWith("reply(") && stmt.endsWith(")")) {
            String arg = evalExpr(stmt.substring(6, stmt.length() - 1).trim(), vars);
            ZeusPluginManager.sendReply(currentAccount, dialogId, refMsg, arg);
            return;
        }
        if (stmt.startsWith("edit_msg(") && stmt.endsWith(")")) {
            String arg = evalExpr(stmt.substring(9, stmt.length() - 1).trim(), vars);
            if (msgId > 0) ZeusPluginManager.editMessageText(currentAccount, dialogId, msgId, arg);
            return;
        }
        if (stmt.equals("delete_msg()")) {
            if (msgId > 0) {
                AndroidUtilities.runOnUIThread(() -> {
                    ArrayList<Integer> ids = new ArrayList<>(1);
                    ids.add(msgId);
                    MessagesController.getInstance(currentAccount).deleteMessages(ids, null, null, dialogId, 0, true, 0);
                });
            }
            return;
        }
        if (stmt.startsWith("toast(") && stmt.endsWith(")")) {
            String arg = evalExpr(stmt.substring(6, stmt.length() - 1).trim(), vars);
            ZeusPluginManager.showToast(arg);
            return;
        }
        if (stmt.startsWith("stop_call_media()")) {
            ZeusCallMediaController.stop();
            return;
        }
        int eq = findAssignEq(stmt);
        if (eq > 0) {
            String varName = stmt.substring(0, eq).trim();
            String expr = stmt.substring(eq + 1).trim();
            vars.put(varName, evalExpr(expr, vars));
        }
    }

    private static int findAssignEq(String s) {
        boolean inQ = false;
        char qChar = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inQ) {
                if (c == qChar) inQ = false;
                continue;
            }
            if (c == '"' || c == '\'') {
                inQ = true;
                qChar = c;
            } else if (c == '=') {
                if (i + 1 < s.length() && s.charAt(i + 1) == '=') return -1;
                if (i > 0 && (s.charAt(i - 1) == '!' || s.charAt(i - 1) == '<' || s.charAt(i - 1) == '>')) return -1;
                return i;
            }
        }
        return -1;
    }

    private static boolean evalCondition(String cond, Map<String, String> vars) {
        if (cond.contains(" or ")) {
            for (String part : cond.split(" or ")) {
                if (evalCondition(part.trim(), vars)) return true;
            }
            return false;
        }
        if (cond.contains(" and ")) {
            for (String part : cond.split(" and ")) {
                if (!evalCondition(part.trim(), vars)) return false;
            }
            return true;
        }
        if (cond.startsWith("not ")) {
            return !evalCondition(cond.substring(4).trim(), vars);
        }
        if (cond.equals("is_out")) return "True".equals(vars.get("is_out"));
        if (cond.contains(".startswith(") && cond.endsWith(")")) {
            int idx = cond.indexOf(".startswith(");
            String left = evalExpr(cond.substring(0, idx).trim(), vars);
            String arg = evalExpr(cond.substring(idx + 12, cond.length() - 1).trim(), vars);
            return left.startsWith(arg);
        }
        if (cond.contains(".endswith(") && cond.endsWith(")")) {
            int idx = cond.indexOf(".endswith(");
            String left = evalExpr(cond.substring(0, idx).trim(), vars);
            String arg = evalExpr(cond.substring(idx + 10, cond.length() - 1).trim(), vars);
            return left.endsWith(arg);
        }
        if (cond.contains(" not in ")) {
            String[] p = cond.split(" not in ", 2);
            return !evalExpr(p[1].trim(), vars).contains(evalExpr(p[0].trim(), vars));
        }
        if (cond.contains(" in ")) {
            String[] p = cond.split(" in ", 2);
            return evalExpr(p[1].trim(), vars).contains(evalExpr(p[0].trim(), vars));
        }
        if (cond.contains("==")) {
            String[] p = cond.split("==", 2);
            return evalExpr(p[0].trim(), vars).equals(evalExpr(p[1].trim(), vars));
        }
        if (cond.contains("!=")) {
            String[] p = cond.split("!=", 2);
            return !evalExpr(p[0].trim(), vars).equals(evalExpr(p[1].trim(), vars));
        }
        if (cond.contains(">")) {
            String[] p = cond.split(">", 2);
            try { return Long.parseLong(evalExpr(p[0].trim(), vars)) > Long.parseLong(evalExpr(p[1].trim(), vars)); }
            catch (Throwable t) { return false; }
        }
        if (cond.contains("<")) {
            String[] p = cond.split("<", 2);
            try { return Long.parseLong(evalExpr(p[0].trim(), vars)) < Long.parseLong(evalExpr(p[1].trim(), vars)); }
            catch (Throwable t) { return false; }
        }
        String v = evalExpr(cond, vars);
        return !v.isEmpty() && !"False".equalsIgnoreCase(v) && !"0".equals(v);
    }

    private static String evalExpr(String expr, Map<String, String> vars) {
        if (expr == null) return "";
        expr = expr.trim();
        // Handle string concatenation outside quotes
        List<String> parts = splitPlus(expr);
        if (parts.size() > 1) {
            StringBuilder sb = new StringBuilder();
            for (String part : parts) {
                sb.append(evalExpr(part, vars));
            }
            return sb.toString();
        }
        if (expr.startsWith("f\"") && expr.endsWith("\"") && expr.length() >= 3) {
            return formatTemplate(expr.substring(2, expr.length() - 1), vars);
        }
        if (expr.startsWith("f'") && expr.endsWith("'") && expr.length() >= 3) {
            return formatTemplate(expr.substring(2, expr.length() - 1), vars);
        }
        if ((expr.startsWith("\"") && expr.endsWith("\"")) || (expr.startsWith("'") && expr.endsWith("'"))) {
            return expr.substring(1, expr.length() - 1).replace("\\n", "\n");
        }
        if (expr.endsWith(".strip()")) {
            return evalExpr(expr.substring(0, expr.length() - 8), vars).trim();
        }
        if (expr.endsWith(".lower()")) {
            return evalExpr(expr.substring(0, expr.length() - 8), vars).toLowerCase();
        }
        if (expr.endsWith(".upper()")) {
            return evalExpr(expr.substring(0, expr.length() - 8), vars).toUpperCase();
        }
        if (expr.contains(".replace(") && expr.endsWith(")")) {
            int idx = expr.indexOf(".replace(");
            String target = evalExpr(expr.substring(0, idx), vars);
            String argsStr = expr.substring(idx + 9, expr.length() - 1);
            String[] args = argsStr.split(",", 2);
            if (args.length == 2) {
                return target.replace(evalExpr(args[0].trim(), vars), evalExpr(args[1].trim(), vars));
            }
        }
        if (expr.endsWith(":]") && expr.contains("[")) {
            int b = expr.lastIndexOf('[');
            String base = evalExpr(expr.substring(0, b), vars);
            String idxStr = expr.substring(b + 1, expr.length() - 2).trim();
            try {
                int n = Integer.parseInt(idxStr);
                return n >= 0 && n < base.length() ? base.substring(n) : "";
            } catch (Throwable ignored) {}
        }
        if (vars.containsKey(expr)) {
            return vars.get(expr);
        }
        return expr;
    }

    private static List<String> splitPlus(String expr) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQ = false;
        char qChar = 0;
        int paren = 0;
        for (int i = 0; i < expr.length(); i++) {
            char c = expr.charAt(i);
            if (inQ) {
                cur.append(c);
                if (c == qChar) inQ = false;
                continue;
            }
            if (c == '"' || c == '\'') {
                inQ = true;
                qChar = c;
                cur.append(c);
            } else if (c == '(') {
                paren++;
                cur.append(c);
            } else if (c == ')') {
                paren--;
                cur.append(c);
            } else if (c == '+' && paren == 0) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString().trim());
        return out;
    }

    private static String formatTemplate(String tpl, Map<String, String> vars) {
        String out = tpl.replace("\\n", "\n");
        for (Map.Entry<String, String> e : vars.entrySet()) {
            out = out.replace("{" + e.getKey() + "}", e.getValue());
        }
        return out;
    }

    private static String callBridge(String bridgeUrl, String event, int account, long dialogId, long senderId, int msgId, String text, boolean isOut) {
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
            FileLog.e("ZeusPythonBridge error", t);
        }
        return null;
    }

    public static String getAiDocsText() {
        return "# Zeus Python Plugin System — AI & Developer Guide\n\n"
                + "Write a plugin in Python syntax using the structure below. You can paste the code directly in "
                + "**Zeus Settings → پلاگین‌ها → افزودن پلاگین جدید** or import a `.py` file.\n\n"
                + "## 1. Header Metadata\n"
                + "```python\n"
                + "# id: my_plugin\n"
                + "# name: My Plugin\n"
                + "# description: Short description\n"
                + "# version: 1.0\n"
                + "# Optional Termux full-CPython server:\n"
                + "# bridge: http://127.0.0.1:8765\n"
                + "```\n\n"
                + "## 2. Supported Hooks\n"
                + "- `def on_outgoing_text(text, dialog_id):`\n"
                + "  Runs right before sending a message. Return modified text, or `return None` to cancel sending.\n"
                + "- `def on_new_message(text, sender_id, dialog_id, is_out):`\n"
                + "  Runs when a message arrives.\n"
                + "- `def on_message_sent(text, msg_id, dialog_id):`\n"
                + "  Runs after your message is sent (`delete_msg()`, `edit_msg(\"...\")`).\n\n"
                + "## 3. Built-in Helpers\n"
                + "- `send(\"text\")` — send message to current chat\n"
                + "- `reply(\"text\")` — reply to the triggering message\n"
                + "- `edit_msg(\"new text\")` — edit the just-sent message\n"
                + "- `delete_msg()` — delete the just-sent message\n"
                + "- `toast(\"msg\")` — show Android toast\n"
                + "- `text.strip()`, `text.lower()`, `text.upper()`, `text.replace(a, b)`, `text[N:]`\n"
                + "- `if ...:` / `elif ...:` / `else:` with `==`, `!=`, `in`, `.startswith()`, `.endswith()`, `and`, `or`, `not`\n"
                + "- f-strings like `f\"ID: {dialog_id}\"`\n\n"
                + "## 4. Example Plugin (Bold + Ping + Auto-Reply)\n"
                + "```python\n"
                + "# id: quick_helper\n"
                + "# name: دستیار سریع\n"
                + "# description: دستور .ping و .bold و پاسخ خودکار\n"
                + "# version: 1.0\n\n"
                + "def on_outgoing_text(text, dialog_id):\n"
                + "    t = text.strip()\n"
                + "    if t == \".ping\":\n"
                + "        return \"Pong!\"\n"
                + "    elif t == \".id\":\n"
                + "        return f\"Chat ID: {dialog_id}\"\n"
                + "    elif t.lower().startswith(\".bold \"):\n"
                + "        return \"**\" + t[6:] + \"**\"\n"
                + "    return text\n\n"
                + "def on_new_message(text, sender_id, dialog_id, is_out):\n"
                + "    if not is_out and dialog_id > 0 and \"سلام\" in text:\n"
                + "        reply(\"سلام! الان پیامتو دیدم.\")\n"
                + "```\n";
    }
}
