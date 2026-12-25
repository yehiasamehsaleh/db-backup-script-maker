package io.github.yehiasamehsaleh.dbbackup;

public enum Engine {
    MYSQL("MySQL", 3306, "sql.gz"),
    POSTGRESQL("PostgreSQL", 5432, "dump");

    private final String label;
    private final int defaultPort;
    private final String extension;

    Engine(String label, int defaultPort, String extension) {
        this.label = label;
        this.defaultPort = defaultPort;
        this.extension = extension;
    }

    public int defaultPort() {
        return defaultPort;
    }

    /** File name ending of a finished backup, without the leading dot. */
    public String extension() {
        return extension;
    }

    @Override
    public String toString() {
        return label;
    }
}
