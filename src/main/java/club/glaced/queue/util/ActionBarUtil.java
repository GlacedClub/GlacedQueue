package club.glaced.queue.util;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

public final class ActionBarUtil {

    private ActionBarUtil() {
    }

    public static void send(Player player, String legacyMessage) {
        if (tryAdventure(player, legacyMessage)) {
            return;
        }

        if (trySpigot(player, legacyMessage)) {
            return;
        }

        String colored = ChatColor.translateAlternateColorCodes('&', legacyMessage);

        if (tryNms(player, colored)) {
            return;
        }

        player.sendMessage(colored);
    }

    private static boolean tryAdventure(Player player, String legacyMessage) {
        try {
            Class<?> componentClass = Class.forName("net.kyori.adventure.text.Component");
            Class<?> serializerClass = Class.forName(
                    "net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer");

            Object serializer = serializerClass.getMethod("legacySection").invoke(null);
            String colored = ChatColor.translateAlternateColorCodes('&', legacyMessage);

            Object component = serializer.getClass()
                    .getMethod("deserialize", String.class)
                    .invoke(serializer, colored);

            Method sendActionBar = player.getClass().getMethod("sendActionBar", componentClass);
            sendActionBar.invoke(player, component);

            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean trySpigot(Player player, String legacyMessage) {
        try {
            Object spigot = player.getClass().getMethod("spigot").invoke(player);

            Class<?> chatMessageType = Class.forName("net.md_5.bungee.api.ChatMessageType");
            Class<?> baseComponent = Class.forName("net.md_5.bungee.api.chat.BaseComponent");
            Class<?> textComponent = Class.forName("net.md_5.bungee.api.chat.TextComponent");

            Object actionBar = chatMessageType.getField("ACTION_BAR").get(null);
            String colored = ChatColor.translateAlternateColorCodes('&', legacyMessage);
            Object component = textComponent.getConstructor(String.class).newInstance(colored);

            Object components = Array.newInstance(baseComponent, 1);
            Array.set(components, 0, component);

            Method sendMessage = spigot.getClass().getMethod("sendMessage", chatMessageType, components.getClass());
            sendMessage.invoke(spigot, actionBar, components);

            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean tryNms(Player player, String coloredMessage) {
        try {
            String version = Bukkit.getServer().getClass().getPackage().getName().split("\\.")[3];
            String nms = "net.minecraft.server." + version + ".";

            Class<?> chatSerializer = Class.forName(nms + "IChatBaseComponent$ChatSerializer");
            Object chatComponent = chatSerializer
                    .getMethod("a", String.class)
                    .invoke(null, "{\"text\":\"" + coloredMessage + "\"}");

            Class<?> packetClass = Class.forName(nms + "PacketPlayOutChat");
            Class<?> componentInterface = Class.forName(nms + "IChatBaseComponent");
            Object packet;

            if (version.startsWith("v1_8_") || version.startsWith("v1_9_")) {
                Constructor<?> constructor = packetClass.getConstructor(componentInterface, byte.class);

                packet = constructor.newInstance(chatComponent, (byte) 2);
            } else {
                Class<?> typeClass = Class.forName(nms + "ChatMessageType");
                Object type = typeClass.getField("GAME_INFO").get(null);
                Constructor<?> constructor = packetClass.getConstructor(componentInterface, typeClass);

                packet = constructor.newInstance(chatComponent, type);
            }

            Object handle = player.getClass().getMethod("getHandle").invoke(player);
            Object connection = handle.getClass().getField("playerConnection").get(handle);

            Method sendPacket = connection.getClass().getMethod("sendPacket", Class.forName(nms + "Packet"));
            sendPacket.invoke(connection, packet);

            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
