package dev.jiaren.fastfakeplayer.core.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.jiaren.fastfakeplayer.api.BotProfileData;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

public final class JsonBotStorage implements BotStorage {
    private final Path directory;
    private final Logger logger;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    public JsonBotStorage(Path directory, Logger logger) {
        this.directory = directory;
        this.logger = logger;
    }

    @Override
    public String getBackendName() {
        return "json";
    }

    @Override
    public synchronized void init() throws Exception {
        Files.createDirectories(directory);
    }

    @Override
    public synchronized void save(BotProfileData data) throws Exception {
        Files.createDirectories(directory);
        String key = sanitizeKey(data.getKey() != null ? data.getKey() : data.getName());
        data.setKey(key);

        Path target = directory.resolve(key + ".json");
        Path temp = directory.resolve(key + ".json.tmp");
        Files.writeString(temp, gson.toJson(data), StandardCharsets.UTF_8);
        moveAtomicOrReplace(temp, target);
    }

    @Override
    public synchronized Optional<BotProfileData> load(String key) throws Exception {
        Path file = directory.resolve(sanitizeKey(key) + ".json");
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        return Optional.ofNullable(readFile(file));
    }

    @Override
    public synchronized List<BotProfileData> loadAll() throws Exception {
        List<BotProfileData> list = new ArrayList<>();
        if (!Files.isDirectory(directory)) {
            return list;
        }
        try (Stream<Path> stream = Files.list(directory)) {
            List<Path> files = stream
                .filter(p -> p.getFileName().toString().endsWith(".json"))
                .sorted()
                .toList();
            for (Path file : files) {
                BotProfileData data = readFile(file);
                if (data != null) {
                    list.add(data);
                }
            }
        }
        return list;
    }

    @Override
    public synchronized List<BotProfileData> loadResidents() throws Exception {
        List<BotProfileData> residents = new ArrayList<>();
        for (BotProfileData data : loadAll()) {
            if (data.getSettings().isResident()) {
                residents.add(data);
            }
        }
        return residents;
    }

    @Override
    public synchronized boolean delete(String key) throws Exception {
        Path file = directory.resolve(sanitizeKey(key) + ".json");
        return Files.deleteIfExists(file);
    }

    @Override
    public void close() {
    }

    private BotProfileData readFile(Path file) {
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            BotProfileData data = gson.fromJson(json, BotProfileData.class);
            if (data == null || data.getUuid() == null || data.getName() == null) {
                return null;
            }
            return data;
        } catch (Exception e) {
            if (logger != null) {
                logger.log(Level.WARNING, "Failed to read JSON bot profile: " + file.getFileName(), e);
            }
            return null;
        }
    }

    private static void moveAtomicOrReplace(Path temp, Path target) throws IOException {
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String sanitizeKey(String raw) {
        return raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_\\-]", "_");
    }
}
