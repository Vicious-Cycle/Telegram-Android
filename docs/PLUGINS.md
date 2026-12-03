# Zeus Messenger Plugin System — Complete Documentation (English / فارسی)

> **Audit & Status Note:** This document describes **only** what is implemented in the current codebase (`ZeusPlugin.java`, `ZeusPluginManager.java`, `ZeusPythonPluginEngine.java`, `ZeusSettingsActivity.java`, `SendMessagesHelper.java`, `MessagesController.java`). Features not wired in Java (such as `edited`, `deleted`, `callback_button`, `app_start`, `scheduled_timer` hooks, or `forward`/`pin`/`react`/`get_history`/`search` helpers) are explicitly marked **Not Yet Implemented / Untested**.

---

## 1. Codebase Audit (Verified Findings)

- **Registry & Dispatcher:** `org.telegram.messenger.zeus.plugins.ZeusPluginManager`
  - `registerBuiltInPlugins()` starts with **0 built-in plugins** and loads user plugins via `ZeusPythonPluginEngine.loadAll()`.
  - `dispatchNewMessage(currentAccount, message)` is called from `MessagesController.updateInterfaceWithMessages(...)`.
  - `dispatchOutgoingText(currentAccount, peer, message, replyToMsg)` is called from `SendMessagesHelper.sendMessage(SendMessageParams)` before sending.
  - `dispatchMessageSent(currentAccount, dialogId, msgId, text, replyToMsg)` is called from `SendMessagesHelper.performSendMessageRequest(...)` after server confirmation.
- **Why `delete_msg()` in `on_message_sent` could fail previously:**
  - In `SendMessagesHelper.performSendMessageRequest`, `newMsgObj.id` **is** the server ID (`> 0`), not the temporary negative `oldId`. However, when `delete_msg()` ran in a supergroup/channel, `MessagesController.deleteMessagesByPush` / `processUpdateArray` previously checked `dialogMessagesByIds.get(id)` (which could be `null`), causing anti-delete to block deletion. This is now fixed by checking `out == 1` in SQLite `messages_v2` and recording self-deleted IDs.
- **Embedded Runtime Decision:**
  - The custom pure-Java interpreter (`ZeusPythonPluginEngine`) supports variables, lists, dicts, `for`/`while` loops (capped at 10,000 iterations), `try/except`, user-defined `def` functions, `int/str/len/split/join`, and Telegram helpers with **0 MB APK overhead**.
  - For full CPython (`import`, `requests`, `sqlite3`, external libraries), use the built-in **Termux HTTP Bridge** (`# bridge: http://127.0.0.1:8765`). Embedding Chaquopy/CPython directly in the APK would add ~35–45 MB per ABI and require Gradle/NDK build changes.

---

## 2. Plugin Header Format

```python
# id: my_plugin
# name: My Plugin
# description: Short description
# version: 1.0
# bridge: http://127.0.0.1:8765   (optional — for Termux CPython server)
```

---

## 3. Hooks Reference (Implemented)

| Hook Signature | Trigger | Parameters | Return Value |
|---|---|---|---|
| `def on_outgoing_text(text, dialog_id):` | Before message is sent | `text` (str), `dialog_id` (int; `>0` PV, `<0` Group/Channel), `has_reply` (bool) | `str` (modified text) or `None` (cancels sending) |
| `def on_new_message(text, sender_id, dialog_id, is_out):` | When message arrives | `text` (str), `sender_id` (int), `dialog_id` (int), `msg_id` (int), `is_out` (bool) | Ignored |
| `def on_message_sent(text, msg_id, dialog_id):` | After server confirms send | `text` (str), `msg_id` (server int), `dialog_id` (int) | `str` (if changed, edits sent message) |

**Untested / Not Yet Implemented Hooks:** `on_message_edited`, `on_message_deleted`, `on_callback_button`, `on_app_start`, `on_timer`.

---

## 4. Built-in Functions Reference (Implemented)

### Messages & Chat
- `send(text)` — Sends `text` to `dialog_id`. Permission: none.
- `reply(text)` — Replies to triggering message (rate-limited: max 1 reply per 15s per chat/plugin to prevent loops). Permission: none.
- `edit_msg(new_text)` — Edits `msg_id` (use in `on_message_sent`). Permission: none.
- `delete_msg()` — Deletes `msg_id`. Permission: none.
- `delete_msg_after(ms)` — Deletes `msg_id` after `ms` milliseconds. Permission: none.
- `delete_last(count, only_mine=True)` — Fetches history in batches of **100** IDs, shows a **confirmation dialog** with chat title and count, honors `FLOOD_WAIT_X`, and deletes. Permission: **`delete`**.
- `mark_read()` — Marks current dialog as read. Permission: none.
- `get_chat_info()` — Returns dict `{"id": dialog_id, "title": "...", "type": "private|group_or_channel"}`. Permission: none.

### Media, UI, Storage & Network
- `send_file(path)` / `send_photo(path)` — Sends a local file to `dialog_id`. Permission: **`files`**.
- `http_get(url)` / `http_post(url, json_str)` — Performs HTTP request (5s timeout). Permission: **`network`**. *(Untested on device)*
- `save_pref(key, value)` / `get_pref(key, default)` — Per-plugin persistent key/value storage.
- `toast(msg)` — Shows Android Toast.
- `dialog(title, msg)` — Shows AlertDialog.
- `stop_call_media()` — Stops active Call Media playback.

**Untested / Not Yet Implemented Helpers:** `get_history`, `search`, `forward`, `pin`, `react`, `download`, `input_prompt`.

---

## 5. Acceptance Test (`.del 200`)

Install `docs/sample_plugins/del_command.py` in **Zeus Settings → پلاگین‌ها**:
1. Open **Saved Messages**.
2. Type `.del 200` and tap Send.
3. The command `.del 200` is **not sent** (`return None`).
4. A confirmation dialog appears showing `Saved Messages` and `200`.
5. Confirming deletes the last 200 outgoing messages in batches of 100 while honoring `FLOOD_WAIT`.

---

# مستندات کامل سیستم پلاگین زئوس (نسخه فارسی)

## ۱. خلاصه بررسی فنی
- موتور پلاگین (`ZeusPythonPluginEngine.java`) به‌صورت پیش‌فرض **۰ پلاگین** دارد و هیچ کلید نشست یا اطلاعات احراز هویت (Session/Auth) را در اختیار پلاگین قرار نمی‌دهد.
- تمام خطاهای پلاگین‌ها گرفته می‌شوند تا برنامه کرش نکند و در **تنظیمات زئوس → پلاگین‌ها → مشاهده لاگ خطاها** ثبت می‌شوند.
- دسترسی‌های حساس (`delete`، `network`، `files`) برای هر پلاگین به‌صورت جداگانه از کاربر اجازه می‌گیرند.

## ۲. هوک‌های پیاده‌سازی‌شده
- `on_outgoing_text(text, dialog_id)`: قبل از ارسال پیام اجرا می‌شود. با `return None` ارسال لغو می‌شود.
- `on_new_message(text, sender_id, dialog_id, is_out)`: هنگام دریافت پیام جدید اجرا می‌شود.
- `on_message_sent(text, msg_id, dialog_id)`: پس از تأیید سرور و دریافت `msg_id` واقعی اجرا می‌شود.

## ۳. قابلیت‌های زبان پایتون پشتیبانی‌شده
- متغیرها، لیست‌ها `[...]` و `.append()`، دیکشنری‌ها `{...}`، اندیس‌گذاری `x[i]` و برش `text[a:b]`
- شرط‌های `if / elif / else`، حلقه‌های `for x in ...:` و `for i in range(n):` و `while` (با سقف امنیتی ۱۰۰۰۰ تکرار)
- مدیریت خطا `try: ... except: ...` و تعریف توابع کمکی `def helper(...):`
- توابع `len()`، `int()`، `str()`، `.split()`، `.join()`، `.strip()`، `.lower()`، `.upper()`، `.replace()`، `.startswith()`، `.endswith()` و `f"..."`

## ۴. تست پذیرش (`.del 200`)
فایل نمونهٔ `docs/sample_plugins/del_command.py` را وارد کنید، در **Saved Messages** بنویسید `.del 200` و ارسال بزنید؛ پیام ارسال نمی‌شود، پنجرهٔ تأیید با نام چت و تعداد ۲۰۰ نمایش داده می‌شود و پس از تأیید در دسته‌های ۱۰۰تایی با رعایت `FLOOD_WAIT` حذف می‌گردد.
