package io.github.yehiasamehsaleh.dbbackup;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;

/** The form window: settings on the left, a preview of every file on the right. */
final class MainWindow {
    final JFrame frame = new JFrame("Database Backup Script Maker");
    final JComboBox<Engine> engine = new JComboBox<>(Engine.values());
    final JComboBox<Shell> shell = new JComboBox<>(Shell.values());
    final JTextField host = new JTextField("localhost", 24);
    final JSpinner port = numberField(Engine.MYSQL.defaultPort(), 1, 65535);
    final JTextField user = new JTextField();
    final JTextField database = new JTextField();
    final JTextField backupFolder = new JTextField();
    final JTextField credentialsFile = new JTextField();
    final JTextField toolFolder = new JTextField();
    final JTextField caFile = new JTextField();
    final JCheckBox allowUnverified = new JCheckBox("Allow a remote server without a CA certificate (not safe)");
    final JSpinner keepDays = numberField(0, 0, 36_500);
    final JButton preview = new JButton("Preview");
    final JButton save = new JButton("Save scripts...");
    final JTabbedPane tabs = new JTabbedPane();
    private int row;

    static void open() {
        SwingUtilities.invokeLater(() -> {
            // Any unexpected error is shown instead of disappearing into a hidden console.
            Thread.currentThread().setUncaughtExceptionHandler((thread, error) -> {
                error.printStackTrace();
                JOptionPane.showMessageDialog(null, error.toString(), "Unexpected error", JOptionPane.ERROR_MESSAGE);
            });
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (ReflectiveOperationException | javax.swing.UnsupportedLookAndFeelException e) {
                System.err.println("Using the default appearance: " + e);
            }
            new MainWindow().frame.setVisible(true);
        });
    }

    MainWindow() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        addRow(form, "Database type", engine, null);
        addRow(form, "Script type", shell, null);
        addRow(form, "Host", host, null);
        addRow(form, "Port", port, null);
        addRow(form, "User", user, null);
        addRow(form, "Database", database, null);
        addRow(form, "Backup folder", backupFolder, "Full path on the computer that runs the script");
        addRow(form, "Credentials file", credentialsFile, "You create this file. The setup tab shows how");
        addRow(form, "Tool folder", toolFolder, "Holds mysqldump or pg_dump. Leave empty to use PATH");
        addRow(form, "CA certificate file", caFile, "Proves the identity of a remote server");
        addRow(form, "", allowUnverified, null);
        addRow(form, "Days to keep backups", keepDays, "0 keeps every backup");

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        buttons.add(preview);
        buttons.add(save);
        addRow(form, "", buttons, null);
        GridBagConstraints filler = new GridBagConstraints();
        filler.gridy = row;
        filler.weighty = 1;
        form.add(new JPanel(), filler);

        tabs.addTab("Preview", new JLabel("Fill in the form and choose Preview.", JLabel.CENTER));
        tabs.setPreferredSize(new Dimension(680, 600));
        frame.add(new JScrollPane(form), BorderLayout.WEST);
        frame.add(tabs, BorderLayout.CENTER);
        frame.getRootPane().setDefaultButton(preview);
        frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        frame.pack();
        frame.setLocationByPlatform(true);

        engine.addActionListener(event -> port.setValue(((Engine) engine.getSelectedItem()).defaultPort()));
        preview.addActionListener(event -> showPreview());
        save.addActionListener(event -> chooseFolderAndSave());
    }

    private static JSpinner numberField(int value, int min, int max) {
        JSpinner spinner = new JSpinner(new SpinnerNumberModel(value, min, max, 1));
        spinner.setEditor(new JSpinner.NumberEditor(spinner, "#"));
        return spinner;
    }

    private void addRow(JPanel form, String text, JComponent field, String hint) {
        GridBagConstraints at = new GridBagConstraints();
        at.gridy = row++;
        at.anchor = GridBagConstraints.LINE_START;
        at.insets = new Insets(4, 0, 0, 12);
        JLabel label = new JLabel(text);
        label.setLabelFor(field);
        form.add(label, at);
        at.gridx = 1;
        at.weightx = 1;
        at.fill = GridBagConstraints.HORIZONTAL;
        at.insets = new Insets(4, 0, 0, 0);
        form.add(field, at);
        if (hint != null) {
            JLabel note = new JLabel(hint);
            note.setForeground(UIManager.getColor("Label.disabledForeground"));
            field.getAccessibleContext().setAccessibleDescription(hint);
            at.gridy = row++;
            at.insets = new Insets(0, 0, 4, 0);
            form.add(note, at);
        }
    }

    BackupConfig readForm() {
        return new BackupConfig(
                (Engine) engine.getSelectedItem(), (Shell) shell.getSelectedItem(),
                host.getText().strip(), (Integer) port.getValue(), user.getText().strip(), database.getText().strip(),
                backupFolder.getText().strip(), toolFolder.getText().strip(), credentialsFile.getText().strip(),
                caFile.getText().strip(), allowUnverified.isSelected(), (Integer) keepDays.getValue());
    }

    private void showPreview() {
        try {
            var files = ScriptGenerator.generate(readForm());
            tabs.removeAll();
            files.forEach((name, content) -> tabs.addTab(name, textView(content)));
        } catch (BackupConfig.InvalidConfigException e) {
            showProblem("Please correct the form", e.getMessage());
        }
    }

    private static Component textView(String content) {
        JTextArea area = new JTextArea(content);
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, area.getFont().getSize() + 1));
        area.setMargin(new Insets(8, 8, 8, 8));
        area.setCaretPosition(0);
        return new JScrollPane(area);
    }

    private void chooseFolderAndSave() {
        BackupConfig config;
        try {
            config = readForm();
        } catch (BackupConfig.InvalidConfigException e) {
            showProblem("Please correct the form", e.getMessage());
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Choose a folder for the scripts");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showSaveDialog(frame) == JFileChooser.APPROVE_OPTION) {
            saveTo(config, chooser.getSelectedFile().toPath());
        }
    }

    private void saveTo(BackupConfig config, Path folder) {
        try {
            List<Path> written;
            try {
                written = ScriptWriter.write(config, folder, false);
            } catch (FileAlreadyExistsException e) {
                int answer = JOptionPane.showConfirmDialog(frame, "Scripts for this database already exist in this folder. Replace them?",
                        "Replace scripts", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                if (answer != JOptionPane.YES_OPTION) {
                    return;
                }
                written = ScriptWriter.write(config, folder, true);
            }
            String list = written.stream().map(Path::toString).collect(Collectors.joining("\n"));
            JOptionPane.showMessageDialog(frame, "Saved:\n" + list + "\n\nRead the SETUP file next.");
        } catch (IOException e) {
            showProblem("Could not save the scripts", e.toString());
        }
    }

    private void showProblem(String title, String message) {
        JOptionPane.showMessageDialog(frame, message, title, JOptionPane.ERROR_MESSAGE);
    }
}
