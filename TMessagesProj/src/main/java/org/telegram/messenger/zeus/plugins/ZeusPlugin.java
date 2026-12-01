package org.telegram.messenger.zeus.plugins;

import org.telegram.messenger.MessageObject;

/**
 * Base interface for all internal Zeus plugins.
 * Implement this interface and register your plugin in {@link ZeusPluginManager}.
 */
public interface ZeusPlugin {

    /** Unique identifier used for saving preferences (e.g. "quick_commands"). */
    String getId();

    /** Human-readable plugin name shown in Zeus Settings. */
    String getName();

    /** Short description of what this plugin does. */
    String getDescription();

    /** Plugin version string (e.g. "1.0"). */
    String getVersion();

    /** Plugin author name. */
    default String getAuthor() {
        return "Zeus";
    }

    /** Whether this plugin should be enabled on first launch. */
    default boolean isEnabledByDefault() {
        return false;
    }

    /** Called when the user enables the plugin. */
    default void onEnable(int currentAccount) {
    }

    /** Called when the user disables the plugin. */
    default void onDisable(int currentAccount) {
    }

    /**
     * Called when a new message is received or added to a chat.
     * Runs on a background/UI thread; wrap UI calls with AndroidUtilities.runOnUIThread.
     */
    default void onNewMessage(int currentAccount, MessageObject message) {
    }

    /**
     * Called right before a text message is sent.
     *
     * @return The (possibly modified) text to send, or {@code null} to cancel sending.
     */
    default String onOutgoingText(int currentAccount, long dialogId, String text) {
        return text;
    }

    /**
     * Called right before a text message is sent, including optional reply context.
     *
     * @return The (possibly modified) text to send, or {@code null} to cancel sending.
     */
    default String onOutgoingText(int currentAccount, long dialogId, String text, MessageObject replyToMsg) {
        return onOutgoingText(currentAccount, dialogId, text);
    }

    /**
     * Called after an outgoing text message is confirmed sent by the server.
     *
     * @return New text to edit the sent message to (and auto-delete), or {@code null} / unchanged text to do nothing.
     */
    default String onMessageSent(int currentAccount, long dialogId, int msgId, String text, MessageObject replyToMsg) {
        return onOutgoingText(currentAccount, dialogId, text, replyToMsg);
    }

    /** Called when a chat screen is opened. */
    default void onChatOpened(int currentAccount, long dialogId) {
    }
}
