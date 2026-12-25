package io.github.yehiasamehsaleh.dbbackup;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Saves generated scripts to a folder. */
public final class ScriptWriter {
    private ScriptWriter() {
    }

    /**
     * Writes every file, or none when one of them exists and {@code overwrite} is false.
     *
     * @return the full paths of the written files
     */
    public static List<Path> write(BackupConfig config, Path folder, boolean overwrite) throws IOException {
        Map<String, String> files = ScriptGenerator.generate(config);
        if (!overwrite) {
            for (String name : files.keySet()) {
                if (Files.exists(folder.resolve(name))) {
                    throw new FileAlreadyExistsException(folder.resolve(name).toString());
                }
            }
        }
        Files.createDirectories(folder);
        List<Path> written = new ArrayList<>();
        for (Map.Entry<String, String> file : files.entrySet()) {
            Path path = folder.resolve(file.getKey()).toAbsolutePath();
            byte[] content = ScriptGenerator.encode(config, file.getValue());
            if (overwrite) {
                Files.write(path, content);
            } else {
                Files.write(path, content, StandardOpenOption.CREATE_NEW);
            }
            if (path.toString().endsWith(".sh") && Files.getFileStore(path).supportsFileAttributeView("posix")) {
                Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwx------"));
            }
            written.add(path);
        }
        return written;
    }
}
