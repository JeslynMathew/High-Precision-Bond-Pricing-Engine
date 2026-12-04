package com.yubi.testkit;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Discovers every *Test.class under the given directory, runs all @Test methods, exits 1 on any failure. */
public final class TestRunner {
    private TestRunner() {}

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        List<String> classes;
        try (Stream<Path> s = Files.walk(root)) {
            classes = s.filter(p -> p.toString().endsWith("Test.class"))
                    .map(p -> root.relativize(p).toString().replace(java.io.File.separatorChar, '.').replaceAll("\\.class$", ""))
                    .sorted().collect(Collectors.toList());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        int passed = 0;
        int failed = 0;
        long start = System.nanoTime();
        for (String cn : classes) {
            Class<?> c = Class.forName(cn);
            Method[] ms = Arrays.stream(c.getDeclaredMethods()).filter(m -> m.isAnnotationPresent(Test.class))
                    .sorted(Comparator.comparing(Method::getName)).toArray(Method[]::new);
            if (ms.length == 0) continue;
            Object inst = c.getDeclaredConstructor().newInstance();
            System.out.println(c.getSimpleName());
            for (Method m : ms) {
                long t0 = System.nanoTime();
                try {
                    m.invoke(inst);
                    passed++;
                    System.out.printf("  PASS  %-58s %6d ms%n", m.getName(), (System.nanoTime() - t0) / 1_000_000);
                } catch (InvocationTargetException e) {
                    failed++;
                    System.out.printf("  FAIL  %s%n        %s%n", m.getName(), e.getCause());
                }
            }
        }
        System.out.printf("%n%d passed, %d failed, %d ms total%n", passed, failed, (System.nanoTime() - start) / 1_000_000);
        if (failed > 0) System.exit(1);
    }
}
