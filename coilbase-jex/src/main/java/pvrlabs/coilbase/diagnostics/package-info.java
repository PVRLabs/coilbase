/**
 * Experimental on-demand diagnostics for CoilBase applications.
 *
 * <p>This package ships in {@code coilbase-jex}. The host-independent API will
 * likely move to {@code coilbase-core} once its contracts stabilize and other
 * hosts need it. HTTP endpoint wiring will remain in {@code coilbase-jex}.
 *
 * <p>Call {@link pvrlabs.coilbase.jex.CoilBaseJexApplication#enableDiagnostics()}
 * before startup to configure {@link pvrlabs.coilbase.diagnostics.Diagnostics}.
 * Choose built-in Basic authentication or explicitly opt out when application
 * access controls cover every diagnostic route.
 * Components can register custom snapshots through
 * {@link pvrlabs.coilbase.diagnostics.DiagnosticRegistry#register(String, java.util.function.Supplier)}.
 * Each application owns its registry and accepts registrations before and after startup.
 */
package pvrlabs.coilbase.diagnostics;
