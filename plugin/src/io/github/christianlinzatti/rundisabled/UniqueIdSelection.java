package io.github.christianlinzatti.rundisabled;

import java.util.List;

import org.eclipse.jdt.core.IAnnotation;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.IType;
import org.eclipse.jdt.core.JavaModelException;

/**
 * Makes Eclipse select a single Quarkus test class by name.
 * <p>
 * Eclipse's JUnit 5 runner up to mid 2025 (eclipse.jdt.ui commit 6e94b0f3, issue #2257) passes the
 * test class as {@code DiscoverySelectors.selectClass(Class)} - a class object that the Eclipse
 * runner already loaded with the AppClassLoader. That bypasses Quarkus' {@code FacadeClassLoader}
 * completely, and {@code QuarkusTestExtension} fails with "should have been loaded with a
 * QuarkusClassLoader, but instead it was loaded with AppClassLoader".
 * <p>
 * If the runner gets a unique id, every Eclipse version uses
 * {@code DiscoverySelectors.selectUniqueId(String)} instead, which loads the class by name through
 * the thread context class loader (= Quarkus' {@code FacadeClassLoader}). So for a launch of one
 * Quarkus test class, {@code -uniqueId [engine:junit-jupiter]/[class:...]} is added. Other launches
 * are not changed.
 */
final class UniqueIdSelection {

	private UniqueIdSelection() {
	}

	static void apply(IJavaProject project, List<String> programArguments) {
		if (programArguments.contains("-uniqueId") || programArguments.contains("-test")) {
			return; // already selected by unique id or by method name
		}
		int index = programArguments.indexOf("-classNames");
		if (index < 0 || index + 1 >= programArguments.size()) {
			return;
		}
		if (index + 2 < programArguments.size() && !programArguments.get(index + 2).startsWith("-")) {
			return; // more than one class
		}
		int loaderIndex = programArguments.indexOf("-testLoaderClass");
		String loader = loaderIndex >= 0 && loaderIndex + 1 < programArguments.size()
				? programArguments.get(loaderIndex + 1) : "";
		if (!loader.contains("junit5") && !loader.contains("junit6")) {
			return; // JUnit 3/4
		}
		String className = programArguments.get(index + 1);
		if (project == null || !isQuarkusTest(project, className)) {
			return;
		}
		programArguments.add("-uniqueId");
		programArguments.add(uniqueId(className));
	}

	/** {@code a.b.Outer$Inner} -&gt; {@code [engine:junit-jupiter]/[class:a.b.Outer]/[nested-class:Inner]} */
	static String uniqueId(String binaryName) {
		String[] parts = binaryName.split("\\$");
		StringBuilder id = new StringBuilder("[engine:junit-jupiter]/[class:").append(parts[0]).append(']');
		for (int i = 1; i < parts.length; i++) {
			id.append("/[nested-class:").append(parts[i]).append(']');
		}
		return id.toString();
	}

	private static boolean isQuarkusTest(IJavaProject project, String binaryName) {
		try {
			IType type = project.findType(binaryName.replace('$', '.'));
			if (type == null) {
				return false;
			}
			if (hasQuarkusTestAnnotation(type)) {
				return true;
			}
			for (IType superclass : type.newSupertypeHierarchy(null).getAllSuperclasses(type)) {
				if (hasQuarkusTestAnnotation(superclass)) {
					return true;
				}
			}
		} catch (JavaModelException e) {
			// leave the launch unchanged
		}
		return false;
	}

	/** {@code @QuarkusTest}, {@code @QuarkusMainTest}, {@code @QuarkusIntegrationTest}, ... */
	private static boolean hasQuarkusTestAnnotation(IType type) throws JavaModelException {
		for (IAnnotation annotation : type.getAnnotations()) {
			String name = annotation.getElementName();
			String simpleName = name.substring(name.lastIndexOf('.') + 1);
			if (simpleName.startsWith("Quarkus") && simpleName.endsWith("Test")) {
				return true;
			}
		}
		return false;
	}
}
