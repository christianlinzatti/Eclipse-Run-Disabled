package io.quarkus.test.junit.launcher;

import io.quarkus.test.junit.classloading.FacadeClassLoader;

/** Minimal stand-in for Quarkus' CustomLauncherInterceptor (same static field). */
public class CustomLauncherInterceptor {
	private static FacadeClassLoader facadeLoader = null;

	public static FacadeClassLoader launcherSessionOpened() throws ClassNotFoundException {
		facadeLoader = new FacadeClassLoader(Thread.currentThread().getContextClassLoader());
		return facadeLoader;
	}
}
