package pvrlabs.coilbase.jex;

import com.fasterxml.jackson.core.JsonParseException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class JexErrorsTest {
    static RuntimeException cycle(RuntimeException inner) {
        var outer = new RuntimeException(inner) {
            private int reads;

            @Override public synchronized Throwable getCause() {
                if (++reads > 10) throw new AssertionError("Repeated cause traversal");
                return super.getCause();
            }
        };
        inner.initCause(outer);
        return outer;
    }

    @Test void cyclicCausesUseOriginalFailureForFallbackOnce() {
        var failure = cycle(new IllegalStateException());
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        assertEquals(503, JexErrors.statusOf(failure, original -> {
            assertSame(failure, original);
            calls.incrementAndGet();
            return 503;
        }));
        assertEquals(1, calls.get());
    }

    @Test void statusOfFindsWrappedJacksonFailure() {
        var wrapped = new RuntimeException("wrapper", new JsonParseException(null, "bad"));
        assertEquals(400, JexErrors.statusOf(wrapped, failure -> 500));
        assertEquals(500, JexErrors.statusOf(new IllegalStateException(), failure -> 500));
    }
}
