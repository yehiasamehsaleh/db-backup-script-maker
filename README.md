# Database Backup Script Maker

A small Java program that writes backup, verify and restore scripts for one MySQL or PostgreSQL database. Fill in a form, or use the command line, and get scripts for PowerShell or Bash that you can read, keep and schedule.

![The form with a script preview](docs/window.png)

## What the scripts do

- **Backup** makes a full copy of the database with `mysqldump` or `pg_dump`, checks that it is complete, and stores a SHA-256 checksum beside it.
- **Verify** checks a backup file later, without contacting the server.
- **Restore** loads a backup into a new database. It stops if the name is already in use, so it cannot overwrite your data.

You also get a `SETUP` file with the exact steps for your settings: the password file, the permissions the backup user needs, and how to run the backup every day.

## Safety

- Passwords are never written into a script. The scripts read a MySQL option file or a PostgreSQL password file that you create.
- Your settings are written as quoted values at the top of each script and are never pasted into a command, so a strange folder name cannot run anything.
- A backup gets its final name only after it passed the completeness check. A failed run leaves no file that looks finished.
- Old backups are deleted only after a new backup succeeded, and only when the whole file name matches this database. By default nothing is deleted.
- A remote server must prove its identity with a certificate, unless you choose to allow an unverified server.

## Run it

You need Java 21 and Maven to build it. The computer that runs the scripts needs the MySQL or PostgreSQL client programs.

```
mvn package
java -jar target/db-backup-script-maker.jar
```

Without options it opens the window. With options it writes the scripts directly:

```
java -jar target/db-backup-script-maker.jar --engine postgresql --shell bash --user backup_user --database shop --backup-folder /srv/backups --credentials-file /home/me/.pgpass --keep-days 30 --output scripts
```

Use `--help` for all options. Then read the `SETUP` file in the output folder.

## Limits

- One script set covers one database.
- Database names may contain letters, digits, `_` and `-`.
- Backup files are not encrypted. Keep the folder private and copy backups to another machine.
- MySQL user accounts are not included. PostgreSQL roles are saved in a separate file, without passwords.
- MySQL tables that do not use InnoDB can be inconsistent if they change during a backup.
- The scripts use options of Oracle's MySQL client programs. MariaDB is not supported.

## Tests

`mvn test` runs the quick tests. The full tests start temporary MySQL and PostgreSQL servers in their own folders and run every script in Windows PowerShell 5.1, PowerShell 7 and Bash. They compare the restored content with the original, damage backups on purpose, use wrong passwords and wrong certificates, and check which old files are deleted.

```
MYSQL_BIN=/path/to/mysql/bin PG_BIN=/path/to/postgresql/bin mvn test -DexcludedTestTags=
```

These also need `openssl`. If your system has several, set `TEST_OPENSSL` and `TEST_BASH`. If `mysqld` is in another folder, set `MYSQLD`. Tested with MySQL 8.0.40 and PostgreSQL 18 on Windows 11.

## Licence

MIT
