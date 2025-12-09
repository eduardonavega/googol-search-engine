package common;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.Properties;

/**
 * Utilitário para carregar configuração de ficheiros .properties.
 */
public class Config {
    private static final Properties props = new Properties();
    private static boolean loaded = false;

    private static void loadOnce() {
        if (loaded) return;
        String file = System.getProperty("googol.config", "config.properties");
        try (FileInputStream fis = new FileInputStream(file)) {
            props.load(fis);
            System.out.println("[Config] Configuração carregada de: " + file);
        } catch (IOException e) {
            System.out.println("[Config] Não foi possível ler " + file + " (usar defaults): " + e.getMessage());
        }
        loaded = true;
    }

    public static String get(String key, String defaultValue) {
        loadOnce();
        return props.getProperty(key, defaultValue);
    }

    public static int getInt(String key, int defaultValue) {
        loadOnce();
        String v = props.getProperty(key);
        if (v == null) return defaultValue;
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}

