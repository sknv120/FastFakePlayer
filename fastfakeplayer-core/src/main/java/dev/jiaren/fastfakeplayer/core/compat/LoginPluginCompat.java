package dev.jiaren.fastfakeplayer.core.compat;

import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

public final class LoginPluginCompat {
    private final JavaPlugin plugin;
    private final PluginConfig config;
    private final Logger logger;

    private boolean authMeDetected;
    private boolean catSeedDetected;
    private boolean loginSecurityDetected;
    private boolean libreLoginDetected;

    public LoginPluginCompat(JavaPlugin plugin, PluginConfig config, Logger logger) {
        this.plugin = plugin;
        this.config = config;
        this.logger = logger;
        detectPlugins();
    }

    public void detectPlugins() {
        PluginManager pm = Bukkit.getPluginManager();
        this.authMeDetected = pm.isPluginEnabled("AuthMe");
        this.catSeedDetected = pm.isPluginEnabled("CatSeedLogin");
        this.loginSecurityDetected = pm.isPluginEnabled("LoginSecurity");
        this.libreLoginDetected = pm.isPluginEnabled("LibreLogin");

        List<String> detected = new ArrayList<>();
        if (authMeDetected) detected.add("AuthMe");
        if (catSeedDetected) detected.add("CatSeedLogin");
        if (loginSecurityDetected) detected.add("LoginSecurity");
        if (libreLoginDetected) detected.add("LibreLogin");

        if (!detected.isEmpty()) {
            logger.info("Detected login plugin(s) for automatic fake player bypass: " + String.join(", ", detected));
        }
    }

    public void bypassLogin(Player fakePlayer) {
        if (!config.isLoginPluginAutoBypass() || fakePlayer == null) {
            return;
        }
        runBypassNow(fakePlayer);
        // Re-check 2 ticks later for login plugins (e.g., AuthMe async DB load) that finish join handling asynchronously.
        if ((authMeDetected || catSeedDetected) && plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!plugin.isEnabled() || !fakePlayer.isOnline()) {
                    return;
                }
                if (authMeDetected) {
                    bypassAuthMe(fakePlayer);
                }
                if (catSeedDetected) {
                    bypassCatSeedLogin(fakePlayer);
                }
            }, 2L);
        }
    }

    private void runBypassNow(Player fakePlayer) {
        if (authMeDetected) {
            bypassAuthMe(fakePlayer);
        }
        if (catSeedDetected) {
            bypassCatSeedLogin(fakePlayer);
        }
        if (loginSecurityDetected) {
            bypassLoginSecurity(fakePlayer);
        }
        if (libreLoginDetected) {
            bypassLibreLogin(fakePlayer);
        }
    }

    private void bypassAuthMe(Player player) {
        try {
            Class<?> apiClass = Class.forName("fr.xephi.authme.api.v3.AuthMeApi");
            Object api = apiClass.getMethod("getInstance").invoke(null);
            Method isAuthenticated = apiClass.getMethod("isAuthenticated", Player.class);
            boolean authed = Boolean.TRUE.equals(isAuthenticated.invoke(api, player));
            if (!authed) {
                apiClass.getMethod("forceLogin", Player.class).invoke(api, player);
                debug("Bypassed AuthMe login for fake player " + player.getName());
            }
        } catch (Throwable t) {
            debug("AuthMe bypass failed: " + t.getMessage());
        }
    }

    private void bypassCatSeedLogin(Player player) {
        try {
            Class<?> apiClass = Class.forName("cc.baka9.catseedlogin.bukkit.CatSeedLoginAPI");
            Method isLogin = apiClass.getMethod("isLogin", String.class);
            boolean loggedIn = Boolean.TRUE.equals(isLogin.invoke(null, player.getName()));
            if (!loggedIn) {
                try {
                    apiClass.getMethod("forceLogin", Player.class).invoke(null, player);
                } catch (NoSuchMethodException ignored) {
                    Class<?> helperClass = Class.forName("cc.baka9.catseedlogin.bukkit.object.LoginPlayerHelper");
                    helperClass.getMethod("add", String.class).invoke(null, player.getName());
                }
                debug("Bypassed CatSeedLogin for fake player " + player.getName());
            }
        } catch (Throwable t) {
            debug("CatSeedLogin bypass failed: " + t.getMessage());
        }
    }

    private void bypassLoginSecurity(Player player) {
        try {
            Class<?> mainClass = Class.forName("com.lenis0012.bukkit.loginsecurity.LoginSecurity");
            Object sessionManager = mainClass.getMethod("getSessionManager").invoke(null);
            Object session = sessionManager.getClass().getMethod("getPlayerSession", Player.class).invoke(sessionManager, player);
            if (session != null) {
                Method isLoggedIn = session.getClass().getMethod("isLoggedIn");
                if (!Boolean.TRUE.equals(isLoggedIn.invoke(session))) {
                    Class<?> actionClass = Class.forName("com.lenis0012.bukkit.loginsecurity.session.action.BypassAction");
                    Class<?> authServiceClass = Class.forName("com.lenis0012.bukkit.loginsecurity.session.AuthService");
                    Object pluginService = authServiceClass.getMethod("valueOf", String.class).invoke(null, "PLUGIN");
                    Plugin lsPlugin = Bukkit.getPluginManager().getPlugin("LoginSecurity");
                    Object action = actionClass.getConstructor(authServiceClass, Plugin.class).newInstance(pluginService, lsPlugin);
                    Class<?> authActionClass = Class.forName("com.lenis0012.bukkit.loginsecurity.session.AuthAction");
                    session.getClass().getMethod("performAction", authActionClass).invoke(session, action);
                    debug("Bypassed LoginSecurity for fake player " + player.getName());
                }
            }
        } catch (Throwable t) {
            debug("LoginSecurity bypass failed: " + t.getMessage());
        }
    }

    private void bypassLibreLogin(Player player) {
        try {
            Plugin librePlugin = Bukkit.getPluginManager().getPlugin("LibreLogin");
            if (librePlugin == null) {
                return;
            }
            Method getLibreLogin = librePlugin.getClass().getMethod("getLibreLogin");
            Object libreLogin = getLibreLogin.invoke(librePlugin);
            if (libreLogin == null) {
                return;
            }
            Object authHandler = libreLogin.getClass().getMethod("getAuthorizationProvider").invoke(libreLogin);
            if (authHandler != null) {
                Object databaseProvider = libreLogin.getClass().getMethod("getDatabaseProvider").invoke(libreLogin);
                Object user = null;
                try {
                    user = databaseProvider.getClass().getMethod("getByUUID", java.util.UUID.class)
                        .invoke(databaseProvider, player.getUniqueId());
                } catch (Throwable ignored) {
                }
                if (user == null) {
                    try {
                        user = databaseProvider.getClass().getMethod("getByName", String.class)
                            .invoke(databaseProvider, player.getName());
                    } catch (Throwable ignored) {
                    }
                }
                if (user == null) {
                    debug("LibreLogin user record not found for fake player " + player.getName()
                        + "; configure LibreLogin bot whitelist if needed.");
                    return;
                }
                for (Method m : authHandler.getClass().getMethods()) {
                    if (m.getName().equals("authorize") && m.getParameterCount() == 2) {
                        m.invoke(authHandler, user, player);
                        debug("Bypassed LibreLogin for fake player " + player.getName());
                        break;
                    }
                }
            }
        } catch (Throwable t) {
            debug("LibreLogin bypass failed: " + t.getMessage());
        }
    }

    private void debug(String msg) {
        if (config.isDebug()) {
            logger.info("[LoginCompat] " + msg);
        }
    }
}
