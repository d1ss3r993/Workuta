package dev.workutadlc.friend;

import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.ClientSoundModule;
import dev.workutadlc.module.impl.InterfaceModule;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central manager for friend target exclusions, Middle-Click Friend, and .friend chat commands.
 */
public final class FriendManager {
    public static final int FRIEND_COLOR = 0xFF34D399;
    public static final int FRIEND_ON_COLOR = 0xFF042F1E;

    private static final FriendManager INSTANCE = new FriendManager();

    private final Map<String, String> friends = new ConcurrentHashMap<>();
    private final List<String> insertionOrder = new ArrayList<>();
    private volatile boolean middleClickAdd = true;

    private FriendManager() {
    }

    public static FriendManager getInstance() {
        return INSTANCE;
    }

    public synchronized boolean add(String name) {
        String clean = sanitizeName(name);
        if (clean == null) {
            return false;
        }
        String key = clean.toLowerCase(Locale.ROOT);
        if (friends.containsKey(key)) {
            return false;
        }
        friends.put(key, clean);
        insertionOrder.add(key);
        PulseConfig.getInstance().markDirty();
        return true;
    }

    public synchronized boolean remove(String name) {
        String clean = sanitizeName(name);
        if (clean == null) {
            return false;
        }
        String key = clean.toLowerCase(Locale.ROOT);
        if (friends.remove(key) != null) {
            insertionOrder.remove(key);
            PulseConfig.getInstance().markDirty();
            return true;
        }
        return false;
    }

    public synchronized boolean toggle(String name) {
        String clean = sanitizeName(name);
        if (clean == null) {
            return false;
        }
        String key = clean.toLowerCase(Locale.ROOT);
        if (friends.containsKey(key)) {
            friends.remove(key);
            insertionOrder.remove(key);
            PulseConfig.getInstance().markDirty();
            return false;
        }
        friends.put(key, clean);
        insertionOrder.add(key);
        PulseConfig.getInstance().markDirty();
        return true;
    }

    public synchronized void clear() {
        if (!friends.isEmpty()) {
            friends.clear();
            insertionOrder.clear();
            PulseConfig.getInstance().markDirty();
        }
    }

    public boolean isFriend(String name) {
        if (friends.isEmpty()) {
            return false;
        }
        String clean = sanitizeName(name);
        return clean != null && friends.containsKey(clean.toLowerCase(Locale.ROOT));
    }

    public boolean isFriend(Entity entity) {
        if (friends.isEmpty() || !(entity instanceof Avatar)) {
            return false;
        }
        return isFriend(entity.getName().getString());
    }

    public synchronized List<String> getFriends() {
        List<String> out = new ArrayList<>(insertionOrder.size());
        for (String key : insertionOrder) {
            String val = friends.get(key);
            if (val != null) {
                out.add(val);
            }
        }
        return List.copyOf(out);
    }

    public synchronized void setFriends(Collection<String> names) {
        friends.clear();
        insertionOrder.clear();
        if (names == null) {
            return;
        }
        for (String name : names) {
            String clean = sanitizeName(name);
            if (clean != null) {
                String key = clean.toLowerCase(Locale.ROOT);
                if (friends.putIfAbsent(key, clean) == null) {
                    insertionOrder.add(key);
                }
            }
        }
    }

    public int size() {
        return friends.size();
    }

    public boolean isMiddleClickAdd() {
        return middleClickAdd;
    }

    public void setMiddleClickAdd(boolean enabled) {
        if (this.middleClickAdd != enabled) {
            this.middleClickAdd = enabled;
            PulseConfig.getInstance().markDirty();
        }
    }

    public void setMiddleClickAddQuiet(boolean enabled) {
        this.middleClickAdd = enabled;
    }

    public boolean toggleWithFeedback(String name) {
        String clean = sanitizeName(name);
        if (clean == null) {
            return false;
        }
        boolean added = toggle(clean);
        ModuleManager mm = ModuleManager.getInstance();
        InterfaceModule ui = mm.getInterfaceModule();
        if (ui != null) {
            ui.pushInfoNotice(clean, added ? "+FRIEND" : "-FRIEND", added);
        }
        ClientSoundModule sound = mm.getClientSound();
        if (sound != null) {
            sound.playToggle(added);
        }
        sendClientMessage(added
                ? "§a[WorkutaDLC] §fAdded friend: §a" + clean
                : "§c[WorkutaDLC] §fRemoved friend: §c" + clean);
        return added;
    }

    public boolean handleMiddleClick() {
        if (!middleClickAdd || PanicManager.isPanicked()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gui == null || mc.gui.screen() != null) {
            return false;
        }
        if (mc.crosshairPickEntity instanceof Avatar target && target != mc.player) {
            toggleWithFeedback(target.getName().getString());
            return true;
        }
        return false;
    }

    public boolean handleChatCommand(String raw) {
        if (raw == null) {
            return false;
        }
        String trimmed = raw.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        boolean isFriendCmd = lower.equals(".friend") || lower.startsWith(".friend ");
        boolean isShortCmd = lower.equals(".f") || lower.startsWith(".f ");
        if (!isFriendCmd && !isShortCmd) {
            return false;
        }

        String[] parts = trimmed.split("\\s+");
        if (parts.length < 2) {
            sendClientMessage("§e[WorkutaDLC] §7Usage: .friend add <nick> | del <nick> | list | clear");
            return true;
        }

        String sub = parts[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "add" -> {
                if (parts.length < 3) {
                    sendClientMessage("§e[WorkutaDLC] §7Usage: .friend add <nick>");
                } else if (add(parts[2])) {
                    InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
                    if (ui != null) ui.pushInfoNotice(parts[2], "+FRIEND", true);
                    ClientSoundModule sound = ModuleManager.getInstance().getClientSound();
                    if (sound != null) sound.playToggle(true);
                    sendClientMessage("§a[WorkutaDLC] §fAdded friend: §a" + parts[2]);
                } else {
                    sendClientMessage("§7[WorkutaDLC] §fAlready a friend or invalid name: " + parts[2]);
                }
            }
            case "remove", "del", "delete" -> {
                if (parts.length < 3) {
                    sendClientMessage("§e[WorkutaDLC] §7Usage: .friend del <nick>");
                } else if (remove(parts[2])) {
                    InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
                    if (ui != null) ui.pushInfoNotice(parts[2], "-FRIEND", false);
                    ClientSoundModule sound = ModuleManager.getInstance().getClientSound();
                    if (sound != null) sound.playToggle(false);
                    sendClientMessage("§c[WorkutaDLC] §fRemoved friend: §c" + parts[2]);
                } else {
                    sendClientMessage("§7[WorkutaDLC] §fFriend not found: " + parts[2]);
                }
            }
            case "list" -> {
                List<String> list = new ArrayList<>(getFriends());
                if (list.isEmpty()) {
                    sendClientMessage("§7[WorkutaDLC] §fFriends list is empty.");
                } else {
                    sendClientMessage("§a[WorkutaDLC] §fFriends (" + list.size() + "): §a" + String.join("§7, §a", list));
                }
            }
            case "clear" -> {
                clear();
                InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
                if (ui != null) ui.pushInfoNotice("Friends", "CLEARED", false);
                sendClientMessage("§c[WorkutaDLC] §fCleared all friends.");
            }
            default -> sendClientMessage("§e[WorkutaDLC] §7Usage: .friend add <nick> | del <nick> | list | clear");
        }
        return true;
    }

    private static String sanitizeName(String raw) {
        if (raw == null) {
            return null;
        }
        String clean = dev.workutadlc.util.HealthResolver.stripFormatting(raw).trim();
        if (clean.isEmpty() || clean.length() > 32) {
            return null;
        }
        return clean;
    }

    private static void sendClientMessage(String msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            mc.player.sendSystemMessage(Component.literal(msg));
        }
    }
}
