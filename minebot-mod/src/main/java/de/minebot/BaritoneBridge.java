package de.minebot;

import java.lang.reflect.Method;

/**
 * Spricht Baritone per Reflection an, damit die Mod auch ohne Baritone
 * kompiliert und startet (das Panel meldet dann nur, dass Baritone fehlt).
 */
final class BaritoneBridge {
	private static Boolean available;
	private static Method getProvider, getPrimary, getCommandManager, execute, getMineProcess, getBuilderProcess, isActive;

	private BaritoneBridge() {}

	static boolean isAvailable() {
		if (available == null) {
			try {
				ClassLoader cl = BaritoneBridge.class.getClassLoader();
				Class<?> api = Class.forName("baritone.api.BaritoneAPI", true, cl);
				Class<?> provider = Class.forName("baritone.api.IBaritoneProvider", true, cl);
				Class<?> baritone = Class.forName("baritone.api.IBaritone", true, cl);
				Class<?> cmdManager = Class.forName("baritone.api.command.manager.ICommandManager", true, cl);
				Class<?> process = Class.forName("baritone.api.process.IBaritoneProcess", true, cl);

				getProvider = api.getMethod("getProvider");
				getPrimary = provider.getMethod("getPrimaryBaritone");
				getCommandManager = baritone.getMethod("getCommandManager");
				execute = cmdManager.getMethod("execute", String.class);
				getMineProcess = baritone.getMethod("getMineProcess");
				getBuilderProcess = baritone.getMethod("getBuilderProcess");
				isActive = process.getMethod("isActive");
				available = true;
			} catch (Throwable t) {
				available = false;
			}
		}
		return available;
	}

	private static Object primary() throws Exception {
		return getPrimary.invoke(getProvider.invoke(null));
	}

	static boolean execute(String command) {
		if (!isAvailable()) return false;
		try {
			Object cm = getCommandManager.invoke(primary());
			return (Boolean) execute.invoke(cm, command);
		} catch (Throwable t) {
			MineBotClient.msg("§cBaritone-Fehler: " + t);
			return false;
		}
	}

	/** true, solange Baritone abbaut (normaler Modus) oder den Plot abarbeitet (Plot-Modus). */
	static boolean isMining() {
		if (!isAvailable()) return false;
		try {
			Object b = primary();
			return (Boolean) isActive.invoke(getMineProcess.invoke(b))
					|| (Boolean) isActive.invoke(getBuilderProcess.invoke(b));
		} catch (Throwable t) {
			return false;
		}
	}
}
