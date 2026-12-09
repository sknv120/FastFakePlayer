package dev.jiaren.fastfakeplayer.core.bot;

import dev.jiaren.fastfakeplayer.core.compat.PlaceholderApiHook;
import dev.jiaren.fastfakeplayer.core.config.MessageService;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;

import java.util.Map;
import java.util.Objects;

public final class TabDisplayService {
    private static final String BOT_TEAM_NAME = "ffp_bots";

    private final PluginConfig config;
    private final MessageService messages;
    private final PlaceholderApiHook papiHook;
    private String lastAppliedPrefix;
    private String lastAppliedSuffix;

    public TabDisplayService(PluginConfig config, MessageService messages, PlaceholderApiHook papiHook) {
        this.config = config;
        this.messages = messages;
        this.papiHook = papiHook;
        cleanupTeam();
    }

    public void applyTabStyle(FakePlayerInstance instance) {
        Player player = instance.getBukkitPlayer();
        if (player == null) {
            return;
        }
        String ownerName = instance.getOwnerName() == null ? "Console" : instance.getOwnerName();
        String rawFormat = papiHook.parsePlaceholders(player, config.getTabFormat());
        Component tabName = messages.parse(rawFormat, Map.of(
            "name", instance.getName(),
            "owner", ownerName,
            "prefix", config.getNamePrefix(),
            "suffix", config.getNameSuffix()
        ));
        player.playerListName(tabName);
        player.displayName(tabName);

        applyNametagTeam(instance.getName());
    }

    public void refreshTeamStyle() {
        Team team = getOrCreateBotTeam();
        if (team == null) {
            return;
        }
        String rawPrefix = config.getNametagPrefix();
        String rawSuffix = config.getNametagSuffix();
        team.prefix(rawPrefix.isEmpty() ? Component.empty() : messages.parse(rawPrefix, Map.of()));
        team.suffix(rawSuffix.isEmpty() ? Component.empty() : messages.parse(rawSuffix, Map.of()));
        this.lastAppliedPrefix = rawPrefix;
        this.lastAppliedSuffix = rawSuffix;
    }

    private void applyNametagTeam(String entryName) {
        String rawPrefix = config.getNametagPrefix();
        String rawSuffix = config.getNametagSuffix();
        if (rawPrefix.isEmpty() && rawSuffix.isEmpty()) {
            removeFromTeam(entryName);
            return;
        }
        Team team = getOrCreateBotTeam();
        if (team == null) {
            return;
        }
        if (!Objects.equals(rawPrefix, lastAppliedPrefix) || !Objects.equals(rawSuffix, lastAppliedSuffix)) {
            team.prefix(rawPrefix.isEmpty() ? Component.empty() : messages.parse(rawPrefix, Map.of()));
            team.suffix(rawSuffix.isEmpty() ? Component.empty() : messages.parse(rawSuffix, Map.of()));
            this.lastAppliedPrefix = rawPrefix;
            this.lastAppliedSuffix = rawSuffix;
        }
        if (!team.hasEntry(entryName)) {
            team.addEntry(entryName);
        }
    }

    public void removeFromTeam(String entryName) {
        if (entryName == null || entryName.isBlank()) {
            return;
        }
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) {
            return;
        }
        Scoreboard board = manager.getMainScoreboard();
        Team team = board.getTeam(BOT_TEAM_NAME);
        if (team != null && team.hasEntry(entryName)) {
            team.removeEntry(entryName);
        }
    }

    public void cleanupTeam() {
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) {
            return;
        }
        Scoreboard board = manager.getMainScoreboard();
        Team team = board.getTeam(BOT_TEAM_NAME);
        if (team != null) {
            for (String entry : java.util.Set.copyOf(team.getEntries())) {
                team.removeEntry(entry);
            }
        }
        this.lastAppliedPrefix = null;
        this.lastAppliedSuffix = null;
    }

    private Team getOrCreateBotTeam() {
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) {
            return null;
        }
        Scoreboard board = manager.getMainScoreboard();
        Team team = board.getTeam(BOT_TEAM_NAME);
        if (team == null) {
            team = board.registerNewTeam(BOT_TEAM_NAME);
        }
        return team;
    }
}
