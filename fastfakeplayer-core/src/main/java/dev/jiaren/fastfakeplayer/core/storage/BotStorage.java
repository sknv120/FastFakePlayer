package dev.jiaren.fastfakeplayer.core.storage;

import dev.jiaren.fastfakeplayer.api.BotProfileData;

import java.util.List;
import java.util.Optional;

public interface BotStorage extends AutoCloseable {
    String getBackendName();

    void init() throws Exception;

    void save(BotProfileData data) throws Exception;

    Optional<BotProfileData> load(String key) throws Exception;

    List<BotProfileData> loadAll() throws Exception;

    List<BotProfileData> loadResidents() throws Exception;

    boolean delete(String key) throws Exception;

    @Override
    void close();
}
