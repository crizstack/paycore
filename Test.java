import java.util.stream.IntStream;
class Test {
    public static void main(String[] args) {
        var api = new PayCore();
        assert api.apply("charge","a",0).status()==400;
        long created = IntStream.range(0,100).parallel()
            .filter(i -> api.apply("charge","a",550).status()==201).count();
        assert created==1;
        assert api.apply("charge","a",551).status()==409;
        assert api.apply("refund","unknown",0).status()==404;
        assert api.apply("refund","a",0).equals(api.apply("refund","a",0));
        assert api.apply("charge","a",550).body().contains("true");
    }
}
