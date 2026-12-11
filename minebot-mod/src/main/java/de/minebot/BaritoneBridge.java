package de.minebot;

import java.lang.reflect.Method;

/**
 * Spricht Baritone per Reflection an, damit die Mod auch ohne Baritone
 * kompiliert und startet (das Panel meldet dann nur, dass Baritone fehlt).
 */
final class BaritoneBridge {
	private static Boolean available;
	private static Method getProvider, getPrimary, getCommandManager, execute, isActive, builderIsPaused;
	private static Method[] processGetters;
	private static Method getBuilder, getCustomGoal;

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
				Class<?> builder = Class.forName("baritone.api.process.IBuilderProcess", true, cl);

				getProvider = api.getMethod("getProvider");
				getPrimary = provider.getMethod("getPrimaryBaritone");
				getCommandManager = baritone.getMethod("getCommandManager");
				execute = cmdManager.getMethod("execute", String.class);
				isActive = process.getMethod("isActive");
				builderIsPaused = builder.getMethod("isPaused");
				getBuilder = baritone.getMethod("getBuilderProcess");
				getCustomGoal = baritone.getMethod("getCustomGoalProcess");
				processGetters = new Method[]{
						baritone.getMethod("getMineProcess"),
						getBuilder,
						baritone.getMethod("getFarmProcess"),
						baritone.getMethod("getFollowProcess"),
						getCustomGoal
				};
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

	/** true, solange irgendein Baritone-Prozess arbeitet (abbauen, bauen, farmen, sammeln, laufen). */
	static boolean isBusy() {
		if (!isAvailable()) return false;
		try {
			Object b = primary();
			for (Method m : processGetters) {
				if ((Boolean) isActive.invoke(m.invoke(b))) return true;
			}
		} catch (Throwable ignored) {}
		return false;
	}

	/** true, wenn Baritone gerade irgendwo hinläuft (#goto). */
	static boolean isWalking() {
		if (!isAvailable()) return false;
		try {
			return (Boolean) isActive.invoke(getCustomGoal.invoke(primary()));
		} catch (Throwable t) {
			return false;
		}
	}

	/** true, wenn der Builder von selbst pausiert hat – meist weil Material fehlt. */
	static boolean isBuilderStuck() {
		if (!isAvailable()) return false;
		try {
			Object builder = getBuilder.invoke(primary());
			return (Boolean) isActive.invoke(builder) && (Boolean) builderIsPaused.invoke(builder);
		} catch (Throwable t) {
			return false;
		}
	}
}
