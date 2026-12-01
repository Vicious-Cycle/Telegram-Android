# Zeus Internal Plugin System — Developer & AI Guide

This guide explains how to create and register **internal plugins** in Zeus (`Telegram-Android`).  
You can paste this entire document into any AI assistant (ChatGPT, Claude, Gemini, etc.) and ask it to generate a new plugin for you.

---

## 1. Architecture Overview

- **Package:** `org.telegram.messenger.zeus.plugins`
- **Core Interface:** `ZeusPlugin.java`
- **Registry & Dispatcher:** `ZeusPluginManager.java`
- **Settings UI:** `ZeusSettingsActivity.java` (automatically lists every registered plugin with an on/off toggle)

Every plugin is compiled directly into the APK (no dynamic `.dex` loading, no Play Protect flags, full R8 compatibility, and full access to Telegram's client APIs).

---

## 2. `ZeusPlugin` Interface

```java
package org.telegram.messenger.zeus.plugins;

import org.telegram.messenger.MessageObject;

public interface ZeusPlugin {
    String getId();          // Unique ID, e.g. "auto_reply"
    String getName();        // Display name in Zeus Settings
    String getDescription(); // Short description
    String getVersion();     // e.g. "1.0"

    default String getAuthor() { return "Zeus"; }
    default boolean isEnabledByDefault() { return false; }

    default void onEnable(int currentAccount) {}
    default void onDisable(int currentAccount) {}

    // Called when a new message arrives (incoming or outgoing)
    default void onNewMessage(int currentAccount, MessageObject message) {}

    // Called right before a text message is sent.
    // Return modified text, or null to cancel sending.
    default String onOutgoingText(int currentAccount, long dialogId, String text) {
        return text;
    }

    // Called when a chat screen is opened
    default void onChatOpened(int currentAccount, long dialogId) {}
}
```

---

## 3. Built-in Helper APIs (`ZeusPluginManager`)

Inside any plugin, you can use:

- **Send a text message:**
  ```java
  ZeusPluginManager.sendText(currentAccount, dialogId, "Hello!");
  ```
- **Show a Toast:**
  ```java
  ZeusPluginManager.showToast("Done!");
  ```
- **Persist plugin settings (`SharedPreferences`):**
  ```java
  ZeusPluginManager pm = ZeusPluginManager.getInstance();
  pm.putPrefString(getId(), "api_key", "...");
  String key = pm.getPrefString(getId(), "api_key", "");
  pm.putPrefBoolean(getId(), "flag", true);
  boolean flag = pm.getPrefBoolean(getId(), "flag", false);
  ```
- **Check incoming message details:**
  ```java
  if (message == null || message.isOutOwner()) return; // ignore own messages
  long dialogId = message.getDialogId();
  CharSequence text = message.messageText;
  ```

---

## 4. How to Add a New Plugin (2 Steps)

1. **Create your plugin class** in:
   `TMessagesProj/src/main/java/org/telegram/messenger/zeus/plugins/MyNewPlugin.java`
2. **Register it** in `ZeusPluginManager.java` inside `registerBuiltInPlugins()`:
   ```java
   register(new MyNewPlugin());
   ```

It will automatically appear in **Zeus Settings → پلاگین‌های داخلی (Plugins)** with a persistent toggle!

---

## 5. Prompt Template for AI Assistants

Copy and paste this prompt to any AI when you want a new plugin:

> "Using the Zeus Internal Plugin System (`ZeusPlugin` interface and `ZeusPluginManager` helpers in package `org.telegram.messenger.zeus.plugins`), write a complete Java class implementing `ZeusPlugin` that does: **[DESCRIBE YOUR FEATURE HERE]**.  
> Requirements:  
> - Use Java 8/11 syntax compatible with Android.  
> - Do not crash on null `MessageObject` or null `messageText`.  
> - Wrap any UI/Toast calls with `AndroidUtilities.runOnUIThread` or `ZeusPluginManager.showToast`.  
> - Tell me the exact `register(new ...());` line to add to `ZeusPluginManager.registerBuiltInPlugins()`."
