import org.junit.jupiter.api.Disabled;

import io.quarkus.test.junit.classloading.FacadeClassLoader;
import io.quarkus.test.junit.launcher.CustomLauncherInterceptor;

/**
 * Usage: java [-javaagent:agent.jar] -cp fake:junitapi:testclasses SelfTest <expectAgent:true|false>
 */
public class SelfTest {
	public static void main(String[] args) throws Exception {
		boolean expectAgent = Boolean.parseBoolean(args[0]);

		String deactivate = System.getProperty("junit.jupiter.conditions.deactivate");
		check("conditions.deactivate", expectAgent
				? "org.junit.*DisabledCondition,io.quarkus.test.junit.DisabledOnIntegrationTestCondition" : null, deactivate);
		check("java.util.logging.manager", expectAgent ? "org.jboss.logmanager.LogManager" : null,
				System.getProperty("java.util.logging.manager"));

		// Like Eclipse's RemoteTestRunner: the test class is loaded with the app class loader first.
		Class<?> appCopy = Class.forName("com.example.DisabledQuarkusTest");
		// JUnit itself must still see the real @Disabled (it is only switched off via conditions.deactivate)
		check("JUnit sees @Disabled", true, appCopy.isAnnotationPresent(Disabled.class));

		FacadeClassLoader facade = CustomLauncherInterceptor.launcherSessionOpened();
		check("@Disabled @QuarkusTest -> QuarkusClassLoader", expectAgent, facade.wouldBeLoadedAsQuarkusTest("com.example.DisabledQuarkusTest"));

		// Quarkus re-creates the facade (second launcher session / rerun)
		FacadeClassLoader facade2 = CustomLauncherInterceptor.launcherSessionOpened();
		check("@Disabled @QuarkusTest -> QuarkusClassLoader (new facade)", expectAgent, facade2.wouldBeLoadedAsQuarkusTest("com.example.OtherDisabledQuarkusTest"));
		// @QuarkusMainTest is never loaded with a QuarkusClassLoader - also not with the agent
		check("DisabledQuarkusMainTest stays with AppClassLoader", false, facade2.wouldBeLoadedAsQuarkusTest("com.example.DisabledQuarkusMainTest"));
		check("JUnit sees @Disabled on QuarkusMainTest", true,
				Class.forName("com.example.DisabledQuarkusMainTest").isAnnotationPresent(Disabled.class));
		// @QuarkusIntegrationTest is never loaded with a QuarkusClassLoader - also not with the agent
		check("DisabledIT stays with AppClassLoader", false, facade2.wouldBeLoadedAsQuarkusTest("com.example.DisabledIT"));
		System.out.println("SELFTEST OK (agent=" + expectAgent + ")");
	}

	private static void check(String what, Object expected, Object actual) {
		if (expected == null ? actual != null : !expected.equals(actual)) {
			throw new AssertionError(what + ": expected " + expected + " but was " + actual);
		}
		System.out.println("  ok: " + what + " = " + actual);
	}
}
