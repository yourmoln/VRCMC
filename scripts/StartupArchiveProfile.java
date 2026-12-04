import java.awt.AWTEvent;
import java.awt.Frame;
import java.awt.Toolkit;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.prefs.AbstractPreferences;
import java.util.prefs.Preferences;
import java.util.prefs.PreferencesFactory;
import javax.swing.Timer;

// The training launch uses a temporary APPDATA directory
// and in-memory preferences instead of the build user's Windows registry.
public final class StartupArchiveProfile implements PreferencesFactory {
    private final Preferences user = new MemoryPreferences(null, "");
    private final Preferences system = new MemoryPreferences(null, "");

    public static void main(String[] args) throws ReflectiveOperationException {
        System.setProperty("java.util.prefs.PreferencesFactory", StartupArchiveProfile.class.getName());
        Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            if (event instanceof WindowEvent windowEvent
                    && event.getID() == WindowEvent.WINDOW_OPENED
                    && windowEvent.getWindow() instanceof Frame frame
                    && "VRCMC".equals(frame.getTitle())) {
                // Let the chat UI draw before closing the training window.
                Timer timer = new Timer(500, ignored -> finishTraining(frame));
                timer.setRepeats(false);
                timer.start();
            }
        }, AWTEvent.WINDOW_EVENT_MASK);
        Class.forName(System.getProperty("vrcmc.startup.main"))
                .getMethod("main", String[].class)
                .invoke(null, (Object) new String[0]);
    }

    private static void finishTraining(Frame frame) {
        try {
            Files.createFile(Path.of("window-opened"));
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
        frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING));
    }

    @Override
    public Preferences userRoot() {
        return user;
    }

    @Override
    public Preferences systemRoot() {
        return system;
    }

    private static final class MemoryPreferences extends AbstractPreferences {
        private final Map<String, String> values = new HashMap<>();

        private MemoryPreferences(AbstractPreferences parent, String name) {
            super(parent, name);
        }

        @Override protected String getSpi(String key) { return values.get(key); }
        @Override protected void putSpi(String key, String value) { values.put(key, value); }
        @Override protected void removeSpi(String key) { values.remove(key); }
        @Override protected String[] keysSpi() { return values.keySet().toArray(String[]::new); }
        @Override protected String[] childrenNamesSpi() { return new String[0]; }
        @Override protected AbstractPreferences childSpi(String name) { return new MemoryPreferences(this, name); }
        @Override protected void removeNodeSpi() { values.clear(); }
        @Override protected void syncSpi() {}
        @Override protected void flushSpi() {}
    }
}
