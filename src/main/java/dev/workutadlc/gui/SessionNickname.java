package dev.workutadlc.gui;

import java.lang.ref.WeakReference;
import java.util.random.RandomGenerator;
import java.util.regex.Pattern;
import net.minecraft.client.User;

public final class SessionNickname {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{3,16}");
    private static final String[] FIRST = ("Nova Ember Moss Rune Mist Night Blue Quiet Snow Wild "
            + "Echo Ash Cloud Frost Moon Iron Rain Soft Mint Pale Sky Solar Star Red Dusk Drift "
            + "Tiny Swift Lazy Dark Aqua Dust Silent Honey Lime Sunny Neon Lost Lucky Cold").split(" ");
    private static final String[] LAST = ("Fox Wolf Lynx Bear Owl Crow Leaf Finch Ray River Peak "
            + "Stone Hawk Vale Pine Ghost Wing Spark Bloom Kite Wave Shade Blade Pulse Storm "
            + "Byte Wind Cat Fish Flame Lake Orbit Trail Comet Zero Wolfie Raven Light Soul Paw").split(" ");
    private static final String[] LETTERS = {"x","z","V","i","q","s","X","y","K","R"};
    // Switching accounts replaces User. A local alias must not retain a previous signed-in session.
    private record Alias(WeakReference<User> owner, String original, String name) {}
    private static volatile Alias current;

    private SessionNickname() {}
    public static boolean valid(String name) { return name != null && NAME.matcher(name).matches(); }

    static String generate(RandomGenerator rng, String previous) {
        String a = FIRST[rng.nextInt(FIRST.length)], b = LAST[rng.nextInt(LAST.length)];
        String suffix = LETTERS[rng.nextInt(LETTERS.length)];
        String nick = switch (rng.nextInt(8)) {
            case 0 -> a + "_" + b;
            case 1 -> suffix.toLowerCase(java.util.Locale.ROOT) + a + b;
            case 2 -> a.toLowerCase(java.util.Locale.ROOT) + b + suffix;
            case 3 -> a + b + rng.nextInt(2, 100);
            case 4, 5 -> a + b + suffix;
            default -> a + b;
        };
        return nick.equalsIgnoreCase(previous) ? nick + "x" : nick;
    }

    public static String alias(User user) {
        Alias a = current;
        return a != null && a.owner.refersTo(user) ? a.name : null;
    }

    static String original(User user) {
        Alias a = current;
        return a != null && a.owner.refersTo(user) ? a.original : user.getName();
    }

    static void apply(User user, String name) {
        String original = original(user);
        if (original.equals(name)) current = null;
        else if (valid(name)) current = new Alias(new WeakReference<>(user),original,name);
    }
}
