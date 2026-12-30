package com.mahghuuuls.agenttesttoolkit.files;

import java.io.File;
import java.io.FileInputStream;

/** A second program that keeps a file open, as a scanner does: Windows then refuses to replace it. */
public final class FileHolder {

    private FileHolder() {
    }

    public static void main(String[] args) throws Exception {
        try (FileInputStream in = new FileInputStream(new File(args[0]))) {
            System.out.println("holding");
            System.out.flush();
            Thread.sleep(Long.parseLong(args[1]));
        }
    }

    /** Starts it and returns once it holds the file. */
    static Process hold(File file, long millis) throws Exception {
        Process process = new ProcessBuilder(new File(System.getProperty("java.home"), "bin/java").getPath(), "-cp",
                new File(FileHolder.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getPath(),
                FileHolder.class.getName(), file.getPath(), String.valueOf(millis)).redirectErrorStream(true).start();
        java.io.BufferedReader out = new java.io.BufferedReader(new java.io.InputStreamReader(process.getInputStream()));
        String line = out.readLine();
        if (!"holding".equals(line)) {
            throw new IllegalStateException("the holder said " + line);
        }
        return process;
    }
}
