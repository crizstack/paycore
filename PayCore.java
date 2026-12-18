import java.nio.file.*;
import java.io.IOException;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.Executors;
import static java.nio.charset.StandardCharsets.UTF_8;

public class PayCore {
    record Payment(long cents, boolean refunded) {}
    record Reply(int status, String body) {}
    private final Map<String,Payment> payments = new HashMap<>();

    private final Path file;

    PayCore() { file = null; }

    PayCore(Path path) throws IOException {
        file = path.toAbsolutePath();
        if (Files.notExists(file)) return;
        for (String line : Files.readAllLines(file)) {
            String[] fields = line.split(",", -1);
            if (fields.length != 3 || !fields[0].matches("[a-zA-Z0-9_-]{1,64}")
                    || !fields[1].matches("[1-9][0-9]{0,8}") || !fields[2].matches("true|false"))
                throw new IOException("Registro inválido");
            long amount = Long.parseLong(fields[1]);
            if (amount > 100_000_000 || payments.containsKey(fields[0]))
                throw new IOException("Valor inválido ou chave repetida");
            payments.put(fields[0], new Payment(amount, Boolean.parseBoolean(fields[2])));
        }
    }

    private void persist() throws IOException {
        if (file == null) return;
        Path tmp = Files.createTempFile(file.getParent(), "paycore-", ".tmp");
        try {
            try (var out = Files.newBufferedWriter(tmp)) {
                for (var entry : payments.entrySet()) {
                    var p = entry.getValue();
                    out.write(entry.getKey()+","+p.cents+","+p.refunded);
                    out.newLine();
                }
            }
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private Reply summary() {
        long gross = 0, refunds = 0;
        for (Payment payment : payments.values()) {
            gross += payment.cents;
            if (payment.refunded) refunds += payment.cents;
        }
        return new Reply(200, String.format(Locale.ROOT,
            "{\"count\":%d,\"grossCents\":%d,\"refundedCents\":%d,\"netCents\":%d}",
            payments.size(), gross, refunds, gross-refunds));
    }

    // One critical section covers lookup, conflict detection and mutation.
    synchronized Reply apply(String action, String id, long cents) {
        if (action.equals("summary")) return summary();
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
        if (!result.equals(p)) {
            try { persist(); }
            catch (IOException e) {
                if (p == null) payments.remove(id);
                else payments.put(id,p);
                return new Reply(503,"storage_error");
            }
        }
        return new Reply(p == null ? 201 : 200,
            "{\"id\":\""+id+"\",\"cents\":"+result.cents+",\"refunded\":"+result.refunded+"}");
    }

    public static void main(String[] args) throws Exception {
        var api = new PayCore(Path.of("payments.csv"));
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",8081),0);
        server.createContext("/", exchange -> {
            var path = exchange.getRequestURI().getPath().split("/",-1);
            Reply response = new Reply(400,"invalid_request");
            if (path.length == 2 && path[1].equals("summary")) {
                response = exchange.getRequestMethod().equals("GET")
                    ? api.apply("summary","",0) : new Reply(405,"method");
            } else if (path.length >= 3 && !path[1].equals("summary")) {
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
