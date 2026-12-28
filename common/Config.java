package common;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Properties;

public class Config {
    private static final Properties props = new Properties();
    private static boolean loaded = false;

    private static String findConfigFile() {
        String configured = System.getProperty("googol.config");
        if (configured != null) return configured;

        for (String candidate : List.of("config.properties", "config_back.properties", "config_front.properties")) {
            if (new File(candidate).isFile()) return candidate;
        }
        return "config.properties";
    }

    private static synchronized void loadOnce() {
        if (loaded) return;
        
        // 1. Tentar carregar do ficheiro (opcional)
        String file = findConfigFile();
        try (FileInputStream fis = new FileInputStream(file)) {
            props.load(fis);
            System.out.println("[Config] Configuração carregada de: " + file);
        } catch (IOException e) {
            System.out.println("[Config] Ficheiro " + file + " não encontrado. Usando defaults/System properties.");
        }
        loaded = true;
    }

    public static String get(String key, String defaultValue) {
        // 1. Prioridade máxima: System Properties (Docker -Dflag)
        String sysProp = System.getProperty(key);
        if (sysProp != null) {
            return sysProp;
        }

        // 2. Prioridade média: Ficheiro config.properties
        loadOnce();
        return props.getProperty(key, defaultValue);
    }

    public static int getInt(String key, int defaultValue) {
        String v = get(key, null);
        if (v == null) return defaultValue;
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
