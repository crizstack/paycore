import java.util.stream.IntStream;
class Test {
    public static void main(String[] args) throws Exception {
        var api = new PayCore();
        assert api.apply("charge","a",0).status()==400;
        long created = IntStream.range(0,100).parallel()
            .filter(i -> api.apply("charge","a",550).status()==201).count();
        assert created==1;
        assert api.apply("charge","a",551).status()==409;
        assert api.apply("refund","unknown",0).status()==404;
        assert api.apply("refund","a",0).equals(api.apply("refund","a",0));
        assert api.apply("charge","a",550).body().contains("true");
        var dir = java.nio.file.Files.createTempDirectory("paycore");
        var path = dir.resolve("orders.csv");
        var first = new PayCore(path);
        assert first.apply("charge","one",1000).status()==201;
        assert first.apply("charge","two",300).status()==201;
        assert first.apply("refund","one",0).status()==200;
        var second = new PayCore(path);
        assert second.apply("charge","one",1000).status()==200;
        assert second.apply("summary","",0).body().equals(
            "{\"count\":2,\"grossCents\":1300,\"refundedCents\":1000,\"netCents\":300}");
        java.nio.file.Files.delete(path);
        java.nio.file.Files.delete(dir);
        assert second.apply("refund","two",0).status()==503;
        assert second.apply("status","two",0).body().contains("false");
    }
}
