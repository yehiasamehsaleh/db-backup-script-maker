package io.github.yehiasamehsaleh.dbbackup;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** The script language, with the rules for writing a value into it safely. */
public enum Shell {
    POWERSHELL("PowerShell", "ps1", Pattern.compile("([A-Za-z]:\\\\|\\\\\\\\[^\\\\]).*")) {
        /** PowerShell ends a single-quoted string at any of these characters, so each is doubled. */
        @Override
        String quote(String value) {
            return "'" + value.replaceAll("['\u2018\u2019\u201A\u201B]", "$0$0") + "'";
        }

        @Override
        String assign(String name, String value) {
            return "$" + name + " = " + quote(value);
        }

        /** Windows PowerShell 5.1 misreads non-English letters unless the file starts with this mark. */
        @Override
        byte[] encode(String script) {
            return ("\uFEFF" + script.replace("\n", "\r\n")).getBytes(StandardCharsets.UTF_8);
        }
    },

    /** Paths like C:/data are also accepted, for Git Bash on Windows. */
    BASH("Bash", "sh", Pattern.compile("([A-Za-z]:)?/.*")) {
        @Override
        String quote(String value) {
            return "'" + value.replace("'", "'\\''") + "'";
        }

        @Override
        String assign(String name, String value) {
            return name + "=" + quote(value);
        }

        @Override
        byte[] encode(String script) {
            return script.getBytes(StandardCharsets.UTF_8);
        }
    };

    private final String label;
    private final String extension;
    private final Pattern absolutePath;

    Shell(String label, String extension, Pattern absolutePath) {
        this.label = label;
        this.extension = extension;
        this.absolutePath = absolutePath;
    }

    abstract String quote(String value);

    abstract String assign(String name, String value);

    abstract byte[] encode(String script);

    public String extension() {
        return extension;
    }

    boolean isAbsolutePath(String path) {
        return absolutePath.matcher(path).matches();
    }

    @Override
    public String toString() {
        return label;
    }
}
