public class AbsentSmoke {
    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            Smoke.serve(Smoke.database());
            return;
        }
        try (var app = new Smoke(null, true, true)) {
            app.expect(null);
        }
        var db = Smoke.database();
        try (var app = new Smoke(db, true, true); var held = db.getConnection()) {
            app.expect("status=unsupported");
            String memory = app.read("/memory", 200);
            Smoke.check(memory.startsWith("heapUsedBytes="), memory);
            String all = app.read("/all", 200);
            Smoke.check(all.contains("== memory ==\nheapUsedBytes="), all);
        }
    }
}
