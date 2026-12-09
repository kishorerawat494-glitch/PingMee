import java.net.*;
import java.io.*;
import java.util.concurrent.*;
/** Distinguish JVM loopback failure from Gradle dependency or compilation failure. */
class LoopbackProbe {
    static void check(String host) throws Exception {
        InetAddress address = InetAddress.getByName(host);
        try (ServerSocket server = new ServerSocket(0, 1, address)) {
            server.setSoTimeout(3000);
            ExecutorService executor = Executors.newSingleThreadExecutor();
            try {
                Future<Integer> accepted = executor.submit(() -> {
                    try (Socket peer = server.accept()) {
                        peer.setSoTimeout(3000);
                        return peer.getInputStream().read();
                    }
                });
                try (Socket client = new Socket()) {
                    client.connect(new InetSocketAddress(address, server.getLocalPort()), 3000);
                    client.getOutputStream().write(42);
                    client.getOutputStream().flush();
                }
                if (accepted.get(4, TimeUnit.SECONDS) != 42) throw new IOException("Handshake mismatch");
                System.out.println("PASS " + host + " TCP handshake");
            } finally { executor.shutdownNow(); }
        }
    }
    public static void main(String[] args) throws Exception {
        System.out.println("JVM " + System.getProperty("java.version"));
        check("127.0.0.1");
        check("localhost");
        try { check("::1"); } catch (IOException | ExecutionException e) {
            System.out.println("IPv6 loopback unavailable: " + e.getClass().getSimpleName());
        }
        System.out.println("This probe does not establish Gradle daemon connectivity.");
    }
}
