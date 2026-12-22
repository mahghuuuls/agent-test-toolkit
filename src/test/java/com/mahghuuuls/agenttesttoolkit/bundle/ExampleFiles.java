package com.mahghuuuls.agenttesttoolkit.bundle;

import java.io.File;

/** The shipped example bundles, for tests of other packages. */
public final class ExampleFiles {

    private ExampleFiles() {
    }

    public static void seed(File bundlesDirectory) {
        ExampleBundles.seed(bundlesDirectory);
    }
}
