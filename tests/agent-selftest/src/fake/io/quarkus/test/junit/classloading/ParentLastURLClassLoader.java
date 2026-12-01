package io.quarkus.test.junit.classloading;

import java.net.URL;
import java.net.URLClassLoader;

/** Copy of Quarkus' ParentLastURLClassLoader (3.27.2). */
public class ParentLastURLClassLoader extends URLClassLoader {

	private final ClassLoader fallbackParent;

	public ParentLastURLClassLoader(URL[] urls, ClassLoader parent) {
		super(urls, null);
		this.fallbackParent = parent;
	}

	@Override
	public Class<?> loadClass(String name) throws ClassNotFoundException {
		try {
			return super.loadClass(name);
		} catch (ClassNotFoundException e) {
			if (fallbackParent != null) {
				return fallbackParent.loadClass(name);
			}
			throw e;
		}
	}
}
