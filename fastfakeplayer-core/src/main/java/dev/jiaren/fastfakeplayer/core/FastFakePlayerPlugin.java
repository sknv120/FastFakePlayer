package dev.jiaren.fastfakeplayer.core;

import dev.jiaren.fastfakeplayer.api.NmsBotAdapter;
import dev.jiaren.fastfakeplayer.core.bot.ActionEngine;
import dev.jiaren.fastfakeplayer.core.bot.AutoEatService;
import dev.jiaren.fastfakeplayer.core.bot.AutoFishService;
import dev.jiaren.fastfakeplayer.core.bot.AutoReplenishService;
import dev.jiaren.fastfakeplayer.core.bot.BotManager;
import dev.jiaren.fastfakeplayer.core.bot.CombatService;
import dev.jiaren.fastfakeplayer.core.bot.InventoryGuiManager;
import dev.jiaren.fastfakeplayer.core.bot.TabDisplayService;
import dev.jiaren.fastfakeplayer.core.bot.ToolGuardService;
import dev.jiaren.fastfakeplayer.core.command.FastFakePlayerCommands;
import dev.jiaren.fastfakeplayer.core.compat.LoginPluginCompat;
import dev.jiaren.fastfakeplayer.core.compat.PlaceholderApiHook;
import dev.jiaren.fastfakeplayer.core.config.MessageService;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import dev.jiaren.fastfakeplayer.core.gui.BotMenuGuiManager;
import dev.jiaren.fastfakeplayer.core.gui.ChatInputManager;
import dev.jiaren.fastfakeplayer.core.listener.FakePlayerListener;
import dev.jiaren.fastfakeplayer.core.nav.FollowService;
import dev.jiaren.fastfakeplayer.core.nav.NavigationService;
import dev.jiaren.fastfakeplayer.core.nms.NmsVersionRouter;
import dev.jiaren.fastfakeplayer.core.restock.ContainerBindManager;
import dev.jiaren.fastfakeplayer.core.restock.ContainerRestockService;
import dev.jiaren.fastfakeplayer.core.skin.SkinService;
import dev.jiaren.fastfakeplayer.core.storage.BotStorage;
import dev.jiaren.fastfakeplayer.core.storage.StorageFactory;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.logging.Level;

public final class FastFakePlayerPlugin extends JavaPlugin {
    private PluginConfig pluginConfig;
    private MessageService messageService;
    private BotStorage botStorage;
    private SkinService skinService;
    private LoginPluginCompat loginCompat;
    private PlaceholderApiHook papiHook;
    private InventoryGuiManager guiManager;
    private BotMenuGuiManager menuGuiManager;
    private BotManager botManager;
    private FastFakePlayerCommands commands;

    @Override
    public void onEnable() {
        this.pluginConfig = new PluginConfig(this);
        this.messageService = new MessageService(this, pluginConfig);

        NmsBotAdapter nmsAdapter;
        try {
            nmsAdapter = NmsVersionRouter.loadAdapter(getLogger());
        } catch (Throwable t) {
            getLogger().log(Level.SEVERE, "Unable to load NMS adapter for this Paper version. Disabling FastFakePlayer.", t);
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        this.botStorage = StorageFactory.create(getDataFolder().toPath(), pluginConfig, getLogger());
        try {
            this.botStorage.init();
            getLogger().info("Initialized storage backend: " + botStorage.getBackendName());
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "Failed to initialize storage backend (" + botStorage.getBackendName() + "). Disabling plugin.", e);
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        this.skinService = new SkinService(getDataFolder().toPath(), pluginConfig, getLogger());
        this.loginCompat = new LoginPluginCompat(this, pluginConfig, getLogger());
        this.papiHook = new PlaceholderApiHook(getLogger());

        TabDisplayService tabDisplayService = new TabDisplayService(pluginConfig, messageService, papiHook);
        NavigationService navigationService = new NavigationService(pluginConfig);
        FollowService followService = new FollowService(pluginConfig, navigationService);
        ContainerRestockService restockService = new ContainerRestockService(pluginConfig, navigationService);
        ContainerBindManager bindManager = new ContainerBindManager(pluginConfig, messageService);
        ChatInputManager chatInputManager = new ChatInputManager(this, messageService);
        ToolGuardService toolGuardService = new ToolGuardService(pluginConfig, messageService, restockService);
        CombatService combatService = new CombatService(pluginConfig);
        AutoEatService autoEatService = new AutoEatService(pluginConfig, navigationService);
        AutoFishService autoFishService = new AutoFishService(pluginConfig, navigationService, restockService);
        autoFishService.setToolGuardService(toolGuardService);

        AutoReplenishService autoReplenishService = new AutoReplenishService();
        ActionEngine actionEngine = new ActionEngine(autoReplenishService);
        actionEngine.bindServices(autoEatService, autoFishService, toolGuardService, combatService);

        this.guiManager = new InventoryGuiManager(this, messageService);
        restockService.setGuiManager(guiManager);
        toolGuardService.setGuiManager(guiManager);
        autoEatService.setGuiManager(guiManager);
        autoFishService.setGuiManager(guiManager);
        actionEngine.setGuiManager(guiManager);
        this.menuGuiManager = new BotMenuGuiManager(pluginConfig, messageService, guiManager, bindManager, chatInputManager);

        this.botManager = new BotManager(
            this,
            pluginConfig,
            messageService,
            nmsAdapter,
            botStorage,
            skinService,
            loginCompat,
            tabDisplayService,
            actionEngine,
            guiManager,
            navigationService,
            restockService,
            autoEatService,
            autoFishService,
            toolGuardService,
            combatService,
            followService
        );
        this.guiManager.setBotManager(botManager);
        this.menuGuiManager.setBotManager(botManager);

        this.papiHook.registerIfAvailable(this, pluginConfig, botManager);

        Bukkit.getPluginManager().registerEvents(
            new FakePlayerListener(this, pluginConfig, messageService, botManager, guiManager, menuGuiManager, autoFishService, bindManager, chatInputManager),
            this
        );

        this.commands = new FastFakePlayerCommands(this, pluginConfig, botManager, guiManager, menuGuiManager, bindManager, messageService);
        this.commands.register();

        this.botManager.startTasks();
        this.botManager.restoreResidentBots();

        getLogger().info("FastFakePlayer (FFP) v" + getPluginMeta().getVersion()
            + " enabled [NMS=" + nmsAdapter.getTargetVersion()
            + ", Storage=" + botStorage.getBackendName()
            + ", PAPI=" + papiHook.isEnabled() + "]");
    }

    @Override
    public void onDisable() {
        if (commands != null) {
            commands.unregister();
        }
        if (papiHook != null) {
            papiHook.unregister();
        }
        if (botManager != null) {
            botManager.shutdown();
        }
        if (skinService != null) {
            skinService.shutdown();
        }
        if (botStorage != null) {
            botStorage.close();
        }
        getLogger().info("FastFakePlayer (FFP) disabled cleanly.");
    }

    public void reloadPluginConfig() {
        PluginConfig.StorageType previousStorage = pluginConfig.getStorageType();
        pluginConfig.reload();
        messageService.reload();
        loginCompat.detectPlugins();
        botManager.restartAutoSaveTask();
        botManager.refreshTabDisplayAll();

        if (pluginConfig.getStorageType() != previousStorage) {
            getLogger().warning("Storage backend changed in config.yml (" + previousStorage + " -> "
                + pluginConfig.getStorageType() + "). Please restart the server to switch storage backends safely.");
        }
    }

    public String getActiveStorageBackendName() {
        return botStorage == null ? "none" : botStorage.getBackendName();
    }

    public BotManager getBotManager() {
        return botManager;
    }
}
