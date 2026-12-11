package de.minebot;

import com.mojang.blaze3d.platform.InputConstants;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class MineBotClient implements ClientModInitializer {
	public static final Properties CONFIG = new Properties();

	// Laufzeit-Status
	public static boolean active = false;
	public static String currentLabel = "";
	public static int currentAmount = 0;
	private static int startedTick = 0;

	// Plot-Modus: zwei Ecken (x, y, z) + Tiefe nach unten
	public static int[] corner1 = null;
	public static int[] corner2 = null;
	public static boolean plotMode = false;
	public static boolean legit = false;
	public static final int[] DEPTHS = {5, 10, 20, 40, 0}; // 0 = bis ganz unten
	public static int depthIndex = 1;
	private static int[] activeBox = null; // minX, minY, minZ, maxX, maxY, maxZ
	private static int tickCounter = 0;

	private static KeyMapping panelKey;

	@Override
	public void onInitializeClient() {
		loadConfig();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("minebot", "main"));
		panelKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.minebot.panel", InputConstants.Type.KEYBOARD, InputConstants.KEY_M, category));

		ClientTickEvents.END_CLIENT_TICK.register(MineBotClient::onTick);
	}

	private static void onTick(Minecraft mc) {
		tickCounter++;

		while (panelKey.consumeClick()) {
			if (mc.player != null && mc.gui.screen() == null) {
				mc.gui.setScreen(new MinePanelScreen());
			}
		}

		LocalPlayer player = mc.player;
		if (!active || player == null || tickCounter % 20 != 0) return;

		// 0) Plot verlassen? (Baritone darf am Rand 2 Blöcke Spielraum haben)
		if (activeBox != null) {
			int px = (int) Math.floor(player.getX());
			int pz = (int) Math.floor(player.getZ());
			if (px < activeBox[0] - 2 || px > activeBox[3] + 2 || pz < activeBox[2] - 2 || pz > activeBox[5] + 2) {
				stopMining();
				msg("§cPlot verlassen – sicherheitshalber gestoppt.");
				return;
			}
		}

		// 1) Leben zu niedrig -> abbrechen und nach Hause
		if (player.getHealth() < intConfig("minLeben", 8)) {
			stopMining();
			msg("§cLeben kritisch – Mining abgebrochen.");
			sendServerCommand(CONFIG.getProperty("heim", ""));
			return;
		}

		// 2) Inventar voll
		if (player.getInventory().getFreeSlot() == -1) {
			stopMining();
			msg("§eInventar voll – Mining gestoppt.");
			if (Boolean.parseBoolean(CONFIG.getProperty("heimBeiVollemInventar", "true"))) {
				sendServerCommand(CONFIG.getProperty("heim", ""));
			}
			return;
		}

		// 3) Hunger-Warnung
		if (player.getFoodData().getFoodLevel() <= 6 && tickCounter % 400 == 0) {
			msg("§eDu hast Hunger – iss etwas, sonst regenerierst du kein Leben.");
		}

		// 4) Baritone fertig?
		if (tickCounter - startedTick > 100 && !BaritoneBridge.isMining()) {
			active = false;
			if (activeBox != null) BaritoneBridge.execute("sel clear");
			activeBox = null;
			msg("§aFertig mit " + currentLabel + ".");
		}
	}

	// ---------- Aktionen fürs Panel ----------

	public static void startMining(String label, String[] blocks, int amount) {
		if (!BaritoneBridge.isAvailable()) {
			msg("§cBaritone ist nicht installiert – siehe Anleitung.");
			return;
		}
		BaritoneBridge.execute("set allowParkour false");
		// Legit: nur Blöcke abbauen, die an Luft grenzen (also sichtbar sind) – kein Durch-Wände-Sehen
		BaritoneBridge.execute("set allowOnlyExposedOres " + legit);
		BaritoneBridge.execute("set allowOnlyExposedOresDistance 1");

		if (plotMode) {
			startPlot(label, blocks);
			return;
		}
		if (blocks.length == 0) {
			msg("§c\"Alles\" geht nur im Plot-Modus.");
			return;
		}
		activeBox = null;
		StringBuilder cmd = new StringBuilder("mine");
		if (amount > 0) cmd.append(' ').append(amount);
		for (String b : blocks) cmd.append(' ').append(b);

		if (BaritoneBridge.execute(cmd.toString())) {
			active = true;
			currentLabel = label;
			currentAmount = amount;
			startedTick = tickCounter;
			msg("§aStarte: " + (amount > 0 ? amount + "x " : "") + label);
		} else {
			msg("§cBaritone hat den Befehl abgelehnt: " + cmd);
		}
	}

	/** Baut nur innerhalb der Plot-Box ab – über Baritones Auswahl (#sel). */
	private static void startPlot(String label, String[] blocks) {
		if (corner1 == null || corner2 == null) {
			msg("§cErst beide Plot-Ecken setzen (an die Ecken stellen und Knopf drücken).");
			return;
		}
		int minX = Math.min(corner1[0], corner2[0]), maxX = Math.max(corner1[0], corner2[0]);
		int minZ = Math.min(corner1[2], corner2[2]), maxZ = Math.max(corner1[2], corner2[2]);
		int top = Math.max(corner1[1], corner2[1]) + 30; // auch Bäume o.ä. über dem Boden
		int depth = DEPTHS[depthIndex];
		int bottom = depth == 0 ? intConfig("plotUntergrenze", -63) : Math.min(corner1[1], corner2[1]) - depth;

		BaritoneBridge.execute("sel clear");
		BaritoneBridge.execute("sel pos1 " + minX + " " + top + " " + minZ);
		BaritoneBridge.execute("sel pos2 " + maxX + " " + bottom + " " + maxZ);

		String cmd;
		if (blocks.length == 0) {
			cmd = "sel cleararea";                    // alles im Plot
		} else {
			cmd = "sel replace " + String.join(" ", blocks) + " air"; // nur gewähltes Material
		}

		if (BaritoneBridge.execute(cmd)) {
			active = true;
			currentLabel = label + " (Plot)";
			currentAmount = 0;
			startedTick = tickCounter;
			activeBox = new int[]{minX, bottom, minZ, maxX, top, maxZ};
			msg("§aPlot-Modus: baue " + label + " ab in " + (maxX - minX + 1) + "x" + (maxZ - minZ + 1)
					+ ", Y " + bottom + " bis " + top);
		} else {
			msg("§cBaritone hat den Befehl abgelehnt: " + cmd);
		}
	}

	public static void setCorner(int which) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return;
		int[] c = {(int) Math.floor(p.getX()), (int) Math.floor(p.getY()), (int) Math.floor(p.getZ())};
		if (which == 1) corner1 = c; else corner2 = c;
		msg("Ecke " + which + " gesetzt: " + c[0] + " " + c[1] + " " + c[2]);
	}

	public static void stopMining() {
		active = false;
		activeBox = null;
		BaritoneBridge.execute("stop");
		BaritoneBridge.execute("sel clear");
	}

	public static void sendServerCommand(String command) {
		if (command == null || command.isBlank()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.getConnection() == null) return;
		String c = command.startsWith("/") ? command.substring(1) : command;
		mc.getConnection().sendCommand(c);
	}

	public static void msg(String text) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p != null) p.sendSystemMessage(Component.literal("§6[MineBot]§r " + text));
	}

	// ---------- Config: .minecraft/config/minebot.properties ----------

	private static Path configPath() {
		return FabricLoader.getInstance().getConfigDir().resolve("minebot.properties");
	}

	private static void loadConfig() {
		CONFIG.setProperty("farmwelt", "warp farmwelt");
		CONFIG.setProperty("nether", "warp nether");
		CONFIG.setProperty("heim", "home");
		CONFIG.setProperty("minLeben", "8");
		CONFIG.setProperty("heimBeiVollemInventar", "true");
		CONFIG.setProperty("plotUntergrenze", "-63");

		Path p = configPath();
		try {
			if (Files.exists(p)) {
				try (Reader r = Files.newBufferedReader(p)) { CONFIG.load(r); }
			} else {
				try (Writer w = Files.newBufferedWriter(p)) {
					CONFIG.store(w, "MineBot - Befehle deines Servers (ohne oder mit /)");
				}
			}
		} catch (IOException e) {
			System.err.println("[MineBot] Config-Fehler: " + e.getMessage());
		}
	}

	private static int intConfig(String key, int def) {
		try { return Integer.parseInt(CONFIG.getProperty(key, "" + def).trim()); }
		catch (NumberFormatException e) { return def; }
	}
}
