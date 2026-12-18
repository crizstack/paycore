import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.Executors;
import static java.nio.charset.StandardCharsets.UTF_8;

public class PayCore {
    record Payment(long cents, boolean refunded) {}
    record Reply(int status, String body) {}
    private final Map<String,Payment> payments = new HashMap<>();

    // One critical section covers lookup, conflict detection and mutation.
    synchronized Reply apply(String action, String id, long cents) {
        if (!id.matches("[a-zA-Z0-9_-]{1,64}")) return new Reply(400,"invalid_id");
        Payment p = payments.get(id);
        switch (action) {
            case "charge" -> {
                if (cents <= 0 || cents > 100_000_000) return new Reply(400,"invalid_amount");
                if (p != null && p.cents != cents) return new Reply(409,"key_conflict");
                if (p == null) payments.put(id,new Payment(cents,false));
            }
            case "refund" -> {
                if (p == null) return new Reply(404,"missing");
                payments.put(id,new Payment(p.cents,true));
            }
            case "status" -> { if (p == null) return new Reply(404,"missing"); }
            default -> { return new Reply(404,"unknown_action"); }
        }
        Payment result = payments.get(id);
        return new Reply(p == null ? 201 : 200,
            "{\"id\":\""+id+"\",\"cents\":"+result.cents+",\"refunded\":"+result.refunded+"}");
    }

    public static void main(String[] args) throws Exception {
        var api = new PayCore();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",8081),0);
        server.createContext("/", exchange -> {
            var path = exchange.getRequestURI().getPath().split("/",-1);
            Reply response = new Reply(400,"invalid_request");
            if (path.length >= 3) {
                String method = path[1].equals("status") ? "GET" : "POST";
                if (!exchange.getRequestMethod().equals(method)) response = new Reply(405,"method");
                else if (path.length == (path[1].equals("charge") ? 4 : 3)) {
                    try {
                        response = api.apply(path[1],path[2],path.length == 4 ? Long.parseLong(path[3]) : 0);
                    } catch (NumberFormatException ignored) {}
                }
            }
            byte[] data = response.body.getBytes(UTF_8);
            if (response.status < 300) exchange.getResponseHeaders().set("Content-Type","application/json");
            exchange.sendResponseHeaders(response.status,data.length);
            try (var stream = exchange.getResponseBody()) { stream.write(data); }
        });
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        System.out.println("PayCore · http://127.0.0.1:8081");
    }
}
