package com.xylostr.launcher;

import java.io.BufferedReader;
import java.io.InputStreamReader;

final class Root {
    /** Runs a command as root. Returns its output, or null when it fails. */
    static String run(String command) {
        try {
            Process p = new ProcessBuilder("su", "-c", command).redirectErrorStream(true).start();
            StringBuilder out = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) out.append(line).append('\n');
            }
            return p.waitFor() == 0 ? out.toString() : null;
        } catch (Exception e) {
            return null;
        }
    }

    static String quote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    /** Only real package names may reach a root command. */
    static boolean isPackage(String s) {
        return s != null && s.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+");
    }
}
