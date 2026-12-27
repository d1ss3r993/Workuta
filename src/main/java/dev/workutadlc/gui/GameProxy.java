package dev.workutadlc.gui;

import io.netty.channel.ChannelPipeline;
import io.netty.handler.proxy.Socks5ProxyHandler;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;

/** Session only. Never put proxy credentials in the client config or logs. */
public final class GameProxy {
    private static volatile GameProxy current;
    final String input;
    private final InetSocketAddress endpoint;
    private final String username, password;

    private GameProxy(String input, InetSocketAddress endpoint, String username, String password) {
        this.input = input;
        this.endpoint = endpoint;
        this.username = username;
        this.password = password;
    }

    static GameProxy parse(String input) throws UnknownHostException {
        if (input.isBlank()) return null;
        int split = input.startsWith("[") ? input.indexOf("]:") + 1 : input.indexOf(':');
        if (split <= 0) throw new IllegalArgumentException();
        String host = input.substring(0,split);
        if (host.startsWith("[")) host = host.substring(1,host.length()-1);
        String[] parts = input.substring(split+1).split(":",3);
        if (host.isBlank() || parts.length == 2 || !parts[0].matches("[0-9]{1,5}"))
            throw new IllegalArgumentException();
        int port = Integer.parseInt(parts[0]);
        if (port < 1 || port > 65535) throw new IllegalArgumentException();
        if (parts.length == 3 && (!parts[1].matches("[ -~]{1,255}") || !parts[2].matches("[ -~]{1,255}")))
            throw new IllegalArgumentException();
        return new GameProxy(input,new InetSocketAddress(InetAddress.getByName(host),port),
                parts.length==3 ? parts[1] : null, parts.length==3 ? parts[2] : null);
    }

    static String masked(String input) {
        int start = input.startsWith("[") ? input.indexOf(']')+1 : 0;
        int first = input.indexOf(':',start);
        int second = first<0 ? -1 : input.indexOf(':',first+1);
        if (second<0) return input;
        return input.substring(0,second+1) + "*".repeat(Math.min(16,input.length()-second-1));
    }

    static void apply(GameProxy value) { current = value; }
    static String input() {
        var proxy = current;
        return proxy == null ? "" : proxy.input;
    }

    public static void install(ChannelPipeline pipeline) {
        GameProxy proxy = current;
        if (proxy == null || pipeline.get("workuta_proxy") != null) return;
        var handler = proxy.username == null ? new Socks5ProxyHandler(proxy.endpoint)
                : new Socks5ProxyHandler(proxy.endpoint,proxy.username,proxy.password);
        handler.setConnectTimeoutMillis(10000);
        pipeline.addFirst("workuta_proxy", handler);
    }
}
