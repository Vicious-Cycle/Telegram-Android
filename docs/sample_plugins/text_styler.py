# id: text_styler_sample
# name: استایل و ابزار متن
# description: دستورات .bold / .mono / .ping / .info
# version: 1.0

def on_outgoing_text(text, dialog_id):
    t = text.strip()
    low = t.lower()
    if low == ".ping":
        return "Pong!"
    elif low == ".info":
        info = get_chat_info()
        return f"Chat: {info['title']} | ID: {info['id']}"
    elif low.startswith(".bold "):
        return "**" + t[6:] + "**"
    elif low.startswith(".mono "):
        return "`" + t[6:] + "`"
    return text
