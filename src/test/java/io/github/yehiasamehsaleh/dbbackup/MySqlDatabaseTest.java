package io.github.yehiasamehsaleh.dbbackup;

import java.io.IOException;
import java.nio.file.Path;

class MySqlDatabaseTest extends DatabaseScenarios {
    @Override
    TestServer start(Path folder) throws IOException, InterruptedException {
        return new TestServer.MySql(folder);
    }
}
