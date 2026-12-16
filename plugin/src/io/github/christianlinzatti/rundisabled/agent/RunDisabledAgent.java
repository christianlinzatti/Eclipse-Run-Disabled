package io.github.christianlinzatti.rundisabled.agent;

import java.lang.instrument.Instrumentation;

/**
 * Java agent that is attached to the test JVM by the "JUnit Test (inkl. Disabled)" launch.
 * <p>
 * It does two things:
 * <ol>
 * <li>It deactivates JUnit Jupiter's {@code DisabledCondition} through the documented
 * {@code junit.jupiter.conditions.deactivate} configuration parameter, so that {@code @Disabled}
 * classes and methods are executed.</li>
 * <li>It registers a {@link QuarkusFacadePatcher}. Since Quarkus 3.22 the Quarkus test framework
 * ({@code FacadeClassLoader}) checks for {@code @Disabled} on test classes itself and does
 * <em>not</em> load such classes with a {@code QuarkusClassLoader}. If JUnit then runs the class
 * anyway, {@code QuarkusTestExtension} fails with "... should have been loaded with a
 * QuarkusClassLoader, but instead it was loaded with AppClassLoader". The patcher makes Quarkus
 * ignore {@code @Disabled} as well.</li>
 * </ol>
 * <p>
 * This class must only depend on {@code java.base} and {@code java.instrument}, because the agent
 * jar is assembled from the plugin's class files and runs inside the test JVM.
 */
public final class RunDisabledAgent {

	public static final String DEACTIVATE_PROPERTY = "junit.jupiter.conditions.deactivate";
	public static final String DISABLED_CONDITION_PATTERN = "org.junit.*DisabledCondition";
	/** Quarkus' condition for {@code @DisabledOnIntegrationTest} (registered by {@code @QuarkusIntegrationTest}). */
	public static final String DISABLED_ON_INTEGRATION_TEST_PATTERN = "io.quarkus.test.junit.DisabledOnIntegrationTestCondition";
	/** Set to {@code false} to keep {@code @DisabledOnIntegrationTest} active. */
	public static final String INTEGRATION_TEST_PROPERTY = "rundisabled.disabledOnIntegrationTest";
	public static final String LOG_MANAGER_PROPERTY = "java.util.logging.manager";
	public static final String JBOSS_LOG_MANAGER = "org.jboss.logmanager.LogManager";
	private RunDisabledAgent() {
	}

	public static void premain(String args, Instrumentation instrumentation) {
		install(instrumentation);
	}

	public static void agentmain(String args, Instrumentation instrumentation) {
		install(instrumentation);
	}

	static void install(Instrumentation instrumentation) {
		configureJBossLogManager();
		deactivateDisabledCondition();
		instrumentation.addTransformer(new QuarkusFacadePatcher(), false);
		ExitWatchdog.install();
		log("aktiv - @Disabled wird ignoriert (" + DEACTIVATE_PROPERTY + "="
				+ System.getProperty(DEACTIVATE_PROPERTY) + ")");
		logEclipseRunner();
	}

	/** One line for diagnosis: how the Eclipse runner selects the tests and which runtime it is. */
	static void logEclipseRunner() {
		String command = System.getProperty("sun.java.command", "");
		if (!command.contains("RemoteTestRunner")) {
			return;
		}
		String selection;
		if (command.contains(" -uniqueId ")) {
			selection = "Unique-ID";
		} else if (command.contains(" -test ")) {
			selection = "Methode";
		} else if (command.contains(" -classNames ")) {
			selection = "Klasse (aeltere Eclipse-Versionen umgehen dabei Quarkus' FacadeClassLoader)";
		} else {
			selection = "Paket/Projekt";
		}
		String runtime = "?";
		for (String entry : System.getProperty("java.class.path", "").split(java.io.File.pathSeparator)) {
			int start = entry.indexOf("org.eclipse.jdt.junit5.runtime_");
			if (start < 0) {
				start = entry.indexOf("org.eclipse.jdt.junit6.runtime_");
			}
			if (start >= 0) {
				runtime = entry.substring(start).replace(".jar", "");
				break;
			}
		}
		log("Eclipse-Runner: Auswahl per " + selection + ", " + runtime);
	}

	/**
	 * Quarkus projects set {@code java.util.logging.manager=org.jboss.logmanager.LogManager} for
	 * Maven/Gradle test runs (surefire {@code systemPropertyVariables}), but Eclipse does not read
	 * that. Without it Quarkus prints "The LogManager accessed before the java.util.logging.manager
	 * system property was set". The agent runs before anything else, so it can set it in time.
	 */
	static void configureJBossLogManager() {
		if (System.getProperty(LOG_MANAGER_PROPERTY) != null) {
			return;
		}
		if (ClassLoader.getSystemResource(JBOSS_LOG_MANAGER.replace('.', '/') + ".class") != null) {
			System.setProperty(LOG_MANAGER_PROPERTY, JBOSS_LOG_MANAGER);
			log(LOG_MANAGER_PROPERTY + "=" + JBOSS_LOG_MANAGER + " gesetzt");
		}
	}

	static void deactivateDisabledCondition() {
		addDeactivatePattern(DISABLED_CONDITION_PATTERN);
		if (!"false".equalsIgnoreCase(System.getProperty(INTEGRATION_TEST_PROPERTY))) {
			addDeactivatePattern(DISABLED_ON_INTEGRATION_TEST_PATTERN);
		}
	}

	private static void addDeactivatePattern(String pattern) {
		String current = System.getProperty(DEACTIVATE_PROPERTY);
		if (current == null || current.isBlank()) {
			System.setProperty(DEACTIVATE_PROPERTY, pattern);
		} else if (!current.contains(pattern) && !current.trim().equals("*")) {
			System.setProperty(DEACTIVATE_PROPERTY, current + "," + pattern);
		}
	}

	static void log(String message) {
		System.err.println("[Eclipse-Run-Disabled] " + message);
	}
}
