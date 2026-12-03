# id: del_command
# name: حذف دسته‌ای (.del N)
# description: حذف N پیام آخر خودتان با تأییدیه (مثال: .del 200)
# version: 1.0

def on_outgoing_text(text, dialog_id):
    t = text.strip()
    if t.lower().startswith(".del "):
        try:
            n = int(t[5:])
            if n > 0:
                delete_last(n, True)
            else:
                toast("تعداد باید بیشتر از ۰ باشد")
        except:
            toast("فرمت صحیح: .del 200")
        return None
    return text
