# id: auto_reply_sample
# name: پاسخ خودکار امن
# description: پاسخ خودکار در پی‌وی با ذخیره متن (.setreply متن)
# version: 1.0

def on_outgoing_text(text, dialog_id):
    t = text.strip()
    if t.lower().startswith(".setreply "):
        msg = t[10:].strip()
        save_pref("reply_text", msg)
        toast("متن پاسخ خودکار ذخیره شد")
        return None
    return text

def on_new_message(text, sender_id, dialog_id, is_out):
    if not is_out and dialog_id > 0:
        ans = get_pref("reply_text", "الان آنلاین نیستم، بعداً پیام میدم.")
        reply(ans)
