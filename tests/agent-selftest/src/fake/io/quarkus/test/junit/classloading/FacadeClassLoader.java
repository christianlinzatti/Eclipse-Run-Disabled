package io.quarkus.test.junit.classloading;

import java.io.File;
import java.lang.annotation.Annotation;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Minimal stand-in for Quarkus' FacadeClassLoader (3.22 - 3.27+). Same field names, same peeking
 * class loader (parent last over java.class.path) and the same decision: a test class annotated
 * with @Disabled is NOT treated as a QuarkusTest.
 */
public final class FacadeClassLoader extends ClassLoader {
	private final ClassLoader peekingClassLoader;
	private Class<? extends Annotation> disabledAnnotation;
	private final Class<? extends Annotation> quarkusTestAnnotation;
	private final Class<? extends Annotation> quarkusIntegrationTestAnnotation;

	@SuppressWarnings("unchecked")
	public FacadeClassLoader(ClassLoader parent) throws ClassNotFoundException {
		super(parent);
		URL[] urls = Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator)).map(spec -> {
			try {
				return Path.of(spec).toUri().toURL();
			} catch (MalformedURLException e) {
				throw new RuntimeException(e);
			}
		}).toArray(URL[]::new);
		peekingClassLoader = new ParentLastURLClassLoader(urls, parent);
		ClassLoader annotationLoader = peekingClassLoader;
		disabledAnnotation = (Class<? extends Annotation>) annotationLoader.loadClass("org.junit.jupiter.api.Disabled");
		quarkusTestAnnotation = (Class<? extends Annotation>) annotationLoader.loadClass("io.quarkus.test.junit.QuarkusTest");
		quarkusIntegrationTestAnnotation = (Class<? extends Annotation>) annotationLoader
				.loadClass("io.quarkus.test.junit.QuarkusIntegrationTest");
	}

	/**
	 * Mirrors FacadeClassLoader.loadClass: load an inspection copy, then check for @Disabled and
	 * whether it is a QuarkusTest. @QuarkusMainTest is no QuarkusTest for the facade (its
	 * ExtendWith(QuarkusMainTestExtension) does not contain "QuarkusTestExtension"), so such classes
	 * always stay with the AppClassLoader.
	 *
	 * @return true if the class would be loaded with a QuarkusClassLoader
	 */
	public boolean wouldBeLoadedAsQuarkusTest(String name) throws ClassNotFoundException {
		Class<?> inspectionClass = peekingClassLoader.loadClass(name);
		if (inspectionClass.getClassLoader() != peekingClassLoader) {
			throw new IllegalStateException("inspection class not loaded by the peeking loader");
		}
		boolean isDisabled = inspectionClass.isAnnotationPresent(disabledAnnotation);
		boolean isQuarkusTest = !isDisabled && inspectionClass.isAnnotationPresent(quarkusTestAnnotation);
		// integration tests run against the packaged app and stay with the AppClassLoader
		boolean isIntegrationTest = isQuarkusTest && inspectionClass.isAnnotationPresent(quarkusIntegrationTestAnnotation);
		return isQuarkusTest && !isIntegrationTest;
	}
}
