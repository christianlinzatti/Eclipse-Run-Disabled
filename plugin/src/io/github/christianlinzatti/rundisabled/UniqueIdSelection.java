package io.github.christianlinzatti.rundisabled;

import java.util.List;

import org.eclipse.jdt.core.Flags;
import org.eclipse.jdt.core.IAnnotation;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.IMemberValuePair;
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
		if (project == null) {
			return;
		}
		try {
			IType type = project.findType(className.replace('$', '.'));
			if (type == null || !isQuarkusTest(project, type)) {
				return;
			}
			programArguments.add("-uniqueId");
			programArguments.add(uniqueId(type));
		} catch (JavaModelException e) {
			// leave the launch unchanged
		}
	}

	/**
	 * Only a non-static member class ({@code @Nested}) is a {@code [nested-class:...]} segment.
	 * Static member classes (and member types of interfaces) are test classes of their own:
	 * {@code [class:a.b.Outer$Static]}.
	 */
	static String uniqueId(IType type) throws JavaModelException {
		StringBuilder nested = new StringBuilder();
		IType current = type;
		while (isInnerClass(current)) {
			nested.insert(0, "/[nested-class:" + current.getElementName() + "]");
			current = current.getDeclaringType();
		}
		return "[engine:junit-jupiter]/[class:" + current.getFullyQualifiedName('$') + "]" + nested;
	}

	/** non-static member class, like JUnit's {@code ReflectionUtils.isInnerClass} */
	private static boolean isInnerClass(IType type) throws JavaModelException {
		IType declaring = type.getDeclaringType();
		return declaring != null && !Flags.isStatic(type.getFlags()) && !declaring.isInterface()
				&& !type.isInterface() && !type.isEnum() && !type.isRecord() && !type.isAnnotation();
	}

	private static boolean isQuarkusTest(IJavaProject project, IType type) throws JavaModelException {
		// an inner (@Nested) class belongs to the Quarkus test it is declared in (Quarkus does the
		// same); a static member class is a test class of its own
		IType current = type;
		while (true) {
			if (isQuarkusTestType(project, current)) {
				return true;
			}
			if (!isInnerClass(current)) {
				return false;
			}
			current = current.getDeclaringType();
		}
	}

	private static boolean isQuarkusTestType(IJavaProject project, IType type) throws JavaModelException {
		if (hasQuarkusTestAnnotation(project, type, type, 0)) {
			return true;
		}
		for (IType superclass : type.newSupertypeHierarchy(null).getAllSuperclasses(type)) {
			if (hasQuarkusTestAnnotation(project, superclass, superclass, 0)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * {@code @QuarkusTest}, {@code @QuarkusMainTest}, {@code @QuarkusIntegrationTest}, ...,
	 * {@code @ExtendWith(QuarkusTestExtension.class)} and custom annotations that carry one of them.
	 */
	private static boolean hasQuarkusTestAnnotation(IJavaProject project, IType annotated, IType context, int depth)
			throws JavaModelException {
		for (IAnnotation annotation : annotated.getAnnotations()) {
			String name = annotation.getElementName();
			String simpleName = name.substring(name.lastIndexOf('.') + 1);
			if (simpleName.startsWith("Quarkus") && simpleName.endsWith("Test")) {
				return true;
			}
			if ("ExtendWith".equals(simpleName) && mentionsQuarkusExtension(annotation)) {
				return true;
			}
			if (depth < 3 && !name.startsWith("java.") && !name.startsWith("org.junit.")) {
				IType annotationType = resolve(project, context, name);
				if (annotationType != null && annotationType.isAnnotation()
						&& hasQuarkusTestAnnotation(project, annotationType, annotationType, depth + 1)) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean mentionsQuarkusExtension(IAnnotation annotation) throws JavaModelException {
		for (IMemberValuePair pair : annotation.getMemberValuePairs()) {
			Object value = pair.getValue();
			Object[] values = value instanceof Object[] ? (Object[]) value : new Object[] { value };
			for (Object v : values) {
				if (v instanceof String && ((String) v).contains("Quarkus") && ((String) v).endsWith("TestExtension")) {
					return true;
				}
			}
		}
		return false;
	}

	private static IType resolve(IJavaProject project, IType context, String name) throws JavaModelException {
		if (!context.isBinary()) {
			// also resolves partly qualified names like Outer.MyQuarkusTest
			String[][] resolved = context.resolveType(name);
			if (resolved != null && resolved.length > 0) {
				String fqn = resolved[0][0].isEmpty() ? resolved[0][1] : resolved[0][0] + "." + resolved[0][1];
				return project.findType(fqn);
			}
		}
		return project.findType(name);
	}
}
