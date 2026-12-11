package de.minebot;

import com.mojang.blaze3d.platform.InputConstants;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.BooleanSupplier;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class MineBotClient implements ClientModInitializer {
	public static final Properties CONFIG = new Properties();

	// ================= Status, den die Panels anzeigen =================
	public enum Job { NONE, MINE, PLOT, BUILD, FARM, TREES, PICKUP, FLATTEN, FLOOR, GOTO }

	public static Job job = Job.NONE;
	public static boolean active = false;    // irgendein Auftrag läuft
	public static boolean building = false;  // Auftrag nutzt den Baritone-Builder
	public static boolean paused = false;    // vom Spieler pausiert
	public static String currentLabel = "";
	public static int currentAmount = 0;

	// Plot
	public static int[] corner1 = null;
	public static int[] corner2 = null;
	public static boolean plotMode = false;
	public static final int[] DEPTHS = {5, 10, 20, 40, 0}; // 0 = bis ganz unten
	public static int depthIndex = 1;

	// Schalter (werden in der Config gespeichert)
	public static boolean legit = false;
	public static boolean autoEat = true;
	public static boolean toolSaver = true;

	// Kisten: {kisteX, kisteY, kisteZ, stehX, stehY, stehZ}
	public static final List<int[]> storageChests = new ArrayList<>();
	public static final List<int[]> materialChests = new ArrayList<>();

	// Wegpunkte: Name -> {x, y, z}
	public static final Map<String, int[]> waypoints = new LinkedHashMap<>();

	// Statistik
	public static long statBlocks = 0;
	public static long statTicks = 0;

	// ================= intern =================
	private static KeyMapping panelKey;
	private static int tick = 0;
	private static int startedTick = 0;
	private static int[] activeBox = null; // minX, minY, minZ, maxX, maxY, maxZ
	private static BooleanSupplier restart = null;
	private static boolean needsPickaxe = false;

	// Mehrstufige Aufträge (Baumfarm, Einebnen, Plot einsammeln)
	private enum Phase { NONE, WORK, COLLECT, PLANT, GROW, FILL }
	private static Phase phase = Phase.NONE;
	private static int phaseEnd = 0;
	private static final List<Map.Entry<String, List<BlockPos>>> plantQueue = new ArrayList<>();
	private static String fillBlock = "dirt";

	// Ausflug zu Kisten
	private enum TripType { NONE, DEPOSIT, FETCH }
	private enum TripStep { GO, OPEN, MOVE }
	private static TripType trip = TripType.NONE;
	private static TripStep tripStep = TripStep.GO;
	private static List<int[]> tripChests;
	private static int tripIndex = 0, tripTicks = 0, tripMoved = 0, fetchCount = 0;
	private static final Set<Integer> tripTried = new HashSet<>();

	// Auto-Essen
	private static boolean eating = false;
	private static int eatTicks = 0, prevSlot = 0;

	// Builder hängt fest (Material fehlt)
	private static int stuckTicks = 0;

	@Override
	public void onInitializeClient() {
		loadConfig();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("minebot", "main"));
		panelKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.minebot.panel", InputConstants.Type.KEYBOARD, InputConstants.KEY_M, category));

		ClientTickEvents.END_CLIENT_TICK.register(MineBotClient::onTick);
		ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> {
			if (active) statBlocks++;
		});
	}

	// =====================================================================
	// Tick
	// =====================================================================

	private static void onTick(Minecraft mc) {
		tick++;

		while (panelKey.consumeClick()) {
			if (mc.player != null && mc.gui.screen() == null) {
				mc.gui.setScreen(new MinePanelScreen());
			}
		}

		LocalPlayer player = mc.player;
		if (player == null) return;
		if (!active) {
			if (eating) stopEating(mc, player);
			return;
		}
		statTicks++;

		if (eating) { tickEating(mc, player); return; }
		if (trip != TripType.NONE) { tickTrip(mc, player); return; }
		if (paused) return;

		if (tick % 20 != 0) return;

		// --- Sicherheit ---
		if (activeBox != null && tick - startedTick > 20 * 30) { // 30 s Zeit, um (zurück) in den Bereich zu laufen
			int px = (int) Math.floor(player.getX()), pz = (int) Math.floor(player.getZ());
			if (px < activeBox[0] - 2 || px > activeBox[3] + 2 || pz < activeBox[2] - 2 || pz > activeBox[5] + 2) {
				stopMining();
				msg("§cBereich verlassen – sicherheitshalber gestoppt.");
				return;
			}
		}
		if (player.getHealth() < intConfig("minLeben", 8)) {
			stopMining();
			msg("§cLeben kritisch – gestoppt.");
			sendServerCommand(CONFIG.getProperty("heim", ""));
			return;
		}
		if (autoEat && player.getFoodData().getFoodLevel() <= intConfig("essenAb", 14)) {
			if (startEating(mc, player)) return;
		}
		if (needsPickaxe && toolSaver && !hasUsablePickaxe(player)) {
			stopMining();
			msg("§eKeine Spitzhacke mit genug Haltbarkeit mehr – gestoppt, damit nichts kaputtgeht.");
			return;
		}

		// --- Inventar voll -> einlagern ---
		boolean collecting = job == Job.MINE || job == Job.PLOT || job == Job.FARM || job == Job.TREES || job == Job.PICKUP;
		if (collecting && freeSlots(player) == 0) {
			if (!storageChests.isEmpty()) {
				startTrip(TripType.DEPOSIT);
			} else {
				stopMining();
				msg("§eInventar voll – gestoppt. (Tipp: Lagerkiste unter Extras eintragen)");
				if (Boolean.parseBoolean(CONFIG.getProperty("heimBeiVollemInventar", "true"))) {
					sendServerCommand(CONFIG.getProperty("heim", ""));
				}
			}
			return;
		}

		// --- Builder wartet auf Material ---
		if (building && BaritoneBridge.isBuilderStuck()) {
			stuckTicks += 20;
			if (stuckTicks >= 60) {
				stuckTicks = 0;
				if (!materialChests.isEmpty() && fetchCount < 20) {
					msg("Material fehlt – hole Nachschub aus den Materialkisten.");
					startTrip(TripType.FETCH);
				} else {
					paused = true;
					msg("§eMaterial fehlt. Nachfüllen und im Bau-Panel \"Pause/Weiter\" drücken.");
				}
				return;
			}
		} else {
			stuckTicks = 0;
		}

		// --- Zeitgesteuerte Phasen ---
		if (phase == Phase.COLLECT || phase == Phase.GROW) {
			if (tick >= phaseEnd) nextPhase();
			return;
		}

		// --- Fertig? ---
		if (tick - startedTick > 100 && !BaritoneBridge.isBusy()) {
			nextPhase();
		}
	}

	// =====================================================================
	// Aufträge starten
	// =====================================================================

	private static boolean begin(Job j, String label, int[] box, BooleanSupplier cmd) {
		if (!BaritoneBridge.isAvailable()) {
			msg("§cBaritone ist nicht installiert.");
			return false;
		}
		if (active) stopMining();
		applySettings();
		if (!cmd.getAsBoolean()) return false;
		job = j;
		active = true;
		paused = false;
		building = j == Job.BUILD || j == Job.PLOT || j == Job.FLATTEN || j == Job.FLOOR || j == Job.TREES;
		currentLabel = label;
		activeBox = box;
		restart = cmd;
		startedTick = tick;
		fetchCount = 0;
		return true;
	}

	private static void applySettings() {
		BaritoneBridge.execute("set allowParkour false");
		BaritoneBridge.execute("set allowInventory true");
		BaritoneBridge.execute("set allowOnlyExposedOres " + legit);
		BaritoneBridge.execute("set allowOnlyExposedOresDistance 1");
		BaritoneBridge.execute("set itemSaver " + toolSaver);
		BaritoneBridge.execute("set itemSaverThreshold " + intConfig("werkzeugRest", 10));
	}

	/** Abbauen (normal oder im Plot). */
	public static void startMining(String label, String[] blocks, int amount) {
		needsPickaxe = needsPickaxe(blocks);
		if (plotMode) {
			int[] b = plotBox();
			if (b == null) return;
			String cmd = blocks.length == 0 ? "sel cleararea" : "sel replace " + String.join(" ", blocks) + " air";
			if (begin(Job.PLOT, label + " (Plot)", b, () -> selectBox(b) && BaritoneBridge.execute(cmd))) {
				phase = Phase.WORK;
				msg("§aPlot: baue " + label + " ab, Y " + b[1] + " bis " + b[4]);
			}
			return;
		}
		if (blocks.length == 0) {
			msg("§c\"Alles\" geht nur im Plot-Modus.");
			return;
		}
		StringBuilder cmd = new StringBuilder("mine");
		if (amount > 0) cmd.append(' ').append(amount);
		for (String bl : blocks) cmd.append(' ').append(bl);
		if (begin(Job.MINE, label, null, () -> BaritoneBridge.execute(cmd.toString()))) {
			currentAmount = amount;
			phase = Phase.NONE;
			msg("§aStarte: " + (amount > 0 ? amount + "x " : "") + label);
		}
	}

	public static void startBuild(String fileName, int x, int y, int z) {
		needsPickaxe = false;
		if (begin(Job.BUILD, "Bau: " + fileName, null,
				() -> BaritoneBridge.execute("build " + fileName + " " + x + " " + y + " " + z))) {
			phase = Phase.NONE;
			msg("§aBaue " + fileName + " bei " + x + " " + y + " " + z + ".");
		} else {
			msg("§cKonnte " + fileName + " nicht laden.");
		}
	}

	public static void startLitematica() {
		needsPickaxe = false;
		if (begin(Job.BUILD, "Litematica-Platzierung", null, () -> BaritoneBridge.execute("litematica"))) {
			phase = Phase.NONE;
			msg("§aBaue die Litematica-Platzierung.");
		} else {
			msg("§cKeine Litematica-Platzierung gefunden (Litematica installiert und Schematic platziert?).");
		}
	}

	/** Feld-Farm: ernten + neu pflanzen. Im Plot-Modus nur im Plot. */
	public static void startFieldFarm() {
		needsPickaxe = false;
		if (plotMode) {
			int[] b = plotBox();
			if (b == null) return;
			int ground = groundY();
			int[] fb = {b[0], ground - 1, b[2], b[3], ground + 3, b[5]};
			if (begin(Job.FARM, "Feld-Farm (Plot)", fb, () -> selectBox(fb)
					&& BaritoneBridge.execute("set farmUsingSelection true")
					&& BaritoneBridge.execute("farm"))) {
				phase = Phase.NONE;
				msg("§aFeld-Farm im Plot gestartet. Saatgut ins Inventar legen!");
			}
		} else {
			int r = intConfig("farmRadius", 30);
			if (begin(Job.FARM, "Feld-Farm", null, () -> BaritoneBridge.execute("set farmUsingSelection false")
					&& BaritoneBridge.execute("farm " + r))) {
				phase = Phase.NONE;
				msg("§aFeld-Farm im Umkreis von " + r + " Blöcken gestartet.");
			}
		}
	}

	/** Baumfarm im Bereich zwischen Ecke 1 und 2: fällen, einsammeln, neu pflanzen, warten, wiederholen. */
	public static void startTreeFarm() {
		if (corner1 == null || corner2 == null) {
			msg("§eFür die Baumfarm erst Ecke 1 und 2 setzen (Bereich der Farm).");
			return;
		}
		needsPickaxe = false;
		int ground = groundY();
		int[] box = {Math.min(corner1[0], corner2[0]), ground - 1, Math.min(corner1[2], corner2[2]),
				Math.max(corner1[0], corner2[0]), ground + 40, Math.max(corner1[2], corner2[2])};
		if (begin(Job.TREES, "Baumfarm", box, MineBotClient::treeCut)) {
			phase = Phase.WORK;
		}
	}

	public static void startPickup() {
		needsPickaxe = false;
		if (begin(Job.PICKUP, "Items einsammeln", plotMode ? plotBox() : null, () -> BaritoneBridge.execute("pickup"))) {
			phase = Phase.NONE;
			msg("§aSammle Items in der Nähe ein.");
		}
	}

	/** Plot einebnen: alles über dem Boden weg, Löcher (3 Schichten) mit dem gewählten Block füllen. */
	public static void startFlatten(String block) {
		int[] b = plotBox();
		if (b == null) return;
		needsPickaxe = false;
		fillBlock = block;
		int ground = groundY();
		int[] above = {b[0], ground + 1, b[2], b[3], ground + 40, b[5]};
		int[] guard = {b[0], ground - 2, b[2], b[3], ground + 40, b[5]};
		if (begin(Job.FLATTEN, "Plot einebnen", guard, () -> selectBox(above) && BaritoneBridge.execute("sel cleararea"))) {
			phase = Phase.WORK;
			msg("§aEbne Plot ein: erst abtragen, dann Löcher mit " + block + " füllen.");
		}
	}

	/** Boden ersetzen: die oberste Bodenschicht im Plot komplett durch den gewählten Block ersetzen. */
	public static void startFloor(String block) {
		int[] b = plotBox();
		if (b == null) return;
		needsPickaxe = false;
		int ground = groundY();
		int[] layer = {b[0], ground, b[2], b[3], ground, b[5]};
		if (begin(Job.FLOOR, "Boden: " + block, layer, () -> selectBox(layer) && BaritoneBridge.execute("sel set " + block))) {
			phase = Phase.WORK;
			msg("§aErsetze den Boden im Plot durch " + block + ".");
		}
	}

	public static void gotoWaypoint(String name) {
		int[] p = waypoints.get(name);
		if (p == null) return;
		needsPickaxe = false;
		if (begin(Job.GOTO, "Weg zu " + name, null, () -> BaritoneBridge.execute("goto " + p[0] + " " + p[1] + " " + p[2]))) {
			phase = Phase.NONE;
			msg("Laufe zu " + name + ".");
		}
	}

	// ---------- Phasen ----------

	private static void nextPhase() {
		switch (job) {
			case PLOT -> {
				if (phase == Phase.WORK) { // nach dem Abbauen: liegengebliebene Drops einsammeln
					phase = Phase.COLLECT;
					phaseEnd = tick + 20 * 30;
					BaritoneBridge.execute("sel clear");
					BaritoneBridge.execute("pickup");
					return;
				}
			}
			case FLATTEN -> {
				if (phase == Phase.WORK) {
					phase = Phase.FILL;
					int ground = groundY();
					int[] b = plotBox();
					int[] fill = {b[0], ground - 2, b[2], b[3], ground, b[5]};
					restart = () -> selectBox(fill) && BaritoneBridge.execute("sel replace air water lava " + fillBlock);
					restart.getAsBoolean();
					startedTick = tick;
					return;
				}
			}
			case TREES -> {
				treeNext();
				return;
			}
			default -> {}
		}
		finish();
	}

	private static void finish() {
		String label = currentLabel;
		stopMining();
		msg("§aFertig: " + label + ".");
	}

	// ---------- Baumfarm ----------

	private static final String[] LOGS = {"oak_log", "birch_log", "spruce_log", "jungle_log", "acacia_log",
			"dark_oak_log", "cherry_log", "pale_oak_log"};
	private static final Set<String> SOIL = Set.of("dirt", "grass_block", "podzol", "coarse_dirt", "rooted_dirt",
			"moss_block", "mud", "muddy_mangrove_roots");

	/** Phase "fällen": unterste Stämme merken (für das Neupflanzen), dann alle Stämme im Bereich abbauen. */
	private static boolean treeCut() {
		Minecraft mc = Minecraft.getInstance();
		int[] b = activeBox != null ? activeBox : null;
		if (b == null) {
			int ground = groundY();
			b = new int[]{Math.min(corner1[0], corner2[0]), ground - 1, Math.min(corner1[2], corner2[2]),
					Math.max(corner1[0], corner2[0]), ground + 40, Math.max(corner1[2], corner2[2])};
		}
		Map<String, List<BlockPos>> bySapling = new LinkedHashMap<>();
		int logs = 0;
		for (int x = b[0]; x <= b[3]; x++) {
			for (int z = b[2]; z <= b[5]; z++) {
				for (int y = b[1]; y <= b[4]; y++) {
					BlockPos pos = new BlockPos(x, y, z);
					String name = blockName(mc, pos);
					if (!name.endsWith("_log")) continue;
					logs++;
					if (SOIL.contains(blockName(mc, pos.below()))) {
						String sapling = name.replace("_log", "_sapling");
						bySapling.computeIfAbsent(sapling, k -> new ArrayList<>()).add(pos);
					}
				}
			}
		}
		plantQueue.clear();
		plantQueue.addAll(bySapling.entrySet());
		if (logs == 0) {
			msg("Keine Bäume im Bereich – warte, bis etwas wächst.");
			return BaritoneBridge.execute("sel clear");
		}
		msg("§aFälle " + logs + " Stämme, danach werden " + plantQueue.stream().mapToInt(e -> e.getValue().size()).sum()
				+ " Setzlinge gepflanzt.");
		int[] box = b;
		return selectBox(box) && BaritoneBridge.execute("sel replace " + String.join(" ", LOGS) + " air");
	}

	private static void treeNext() {
		Minecraft mc = Minecraft.getInstance();
		switch (phase) {
			case WORK -> { // gefällt -> Drops und herabfallende Setzlinge einsammeln
				phase = Phase.COLLECT;
				phaseEnd = tick + 20 * intConfig("baumSammelSek", 60);
				BaritoneBridge.execute("sel clear");
				BaritoneBridge.execute("pickup");
				msg("Sammle Holz und Setzlinge ein …");
			}
			case COLLECT, PLANT -> { // nächste Setzling-Sorte pflanzen
				BaritoneBridge.execute("stop");
				while (!plantQueue.isEmpty()) {
					Map.Entry<String, List<BlockPos>> e = plantQueue.remove(0);
					if (mc.player == null || countItem(mc.player, e.getKey()) == 0) {
						msg("§eKeine " + e.getKey() + " im Inventar – diese Sorte wird übersprungen.");
						continue;
					}
					phase = Phase.PLANT;
					BaritoneBridge.execute("sel clear");
					for (BlockPos p : e.getValue()) {
						BaritoneBridge.execute("sel pos1 " + p.getX() + " " + p.getY() + " " + p.getZ());
						BaritoneBridge.execute("sel pos2 " + p.getX() + " " + p.getY() + " " + p.getZ());
					}
					BaritoneBridge.execute("sel set " + e.getKey());
					restart = () -> BaritoneBridge.execute("sel set " + e.getKey());
					startedTick = tick;
					return;
				}
				phase = Phase.GROW;
				phaseEnd = tick + 20 * intConfig("baumWarteSek", 300);
				BaritoneBridge.execute("sel clear");
				msg("Gepflanzt. Warte " + intConfig("baumWarteSek", 300) / 60 + " Min., bis die Bäume wachsen.");
			}
			case GROW -> {
				phase = Phase.WORK;
				restart = MineBotClient::treeCut;
				treeCut();
				startedTick = tick;
			}
			default -> finish();
		}
	}

	// ---------- Steuerung ----------

	public static void togglePause() {
		if (!active) return;
		paused = !paused;
		BaritoneBridge.execute(paused ? "pause" : "resume");
		msg(paused ? "Pausiert." : "Geht weiter.");
	}

	public static void stopMining() {
		Minecraft mc = Minecraft.getInstance();
		if (eating && mc.player != null) stopEating(mc, mc.player);
		active = false;
		building = false;
		paused = false;
		job = Job.NONE;
		phase = Phase.NONE;
		trip = TripType.NONE;
		activeBox = null;
		restart = null;
		plantQueue.clear();
		BaritoneBridge.execute("stop");
		BaritoneBridge.execute("sel clear");
	}

	// =====================================================================
	// Kisten-Ausflüge (einlagern / Material holen)
	// =====================================================================

	private static void startTrip(TripType type) {
		trip = type;
		tripChests = type == TripType.DEPOSIT ? storageChests : materialChests;
		tripIndex = 0;
		tripMoved = 0;
		if (type == TripType.FETCH) fetchCount++;
		BaritoneBridge.execute("stop");
		goToChest();
	}

	private static void goToChest() {
		int[] c = tripChests.get(tripIndex);
		tripStep = TripStep.GO;
		tripTicks = 0;
		tripTried.clear();
		BaritoneBridge.execute("goto " + c[3] + " " + c[4] + " " + c[5]);
	}

	private static void tickTrip(Minecraft mc, LocalPlayer player) {
		tripTicks++;
		int[] c = tripChests.get(tripIndex);
		switch (tripStep) {
			case GO -> {
				if (tripTicks < 20 || BaritoneBridge.isWalking()) {
					if (tripTicks > 20 * 180) { msg("§cKiste nicht erreichbar."); stopMining(); }
					return;
				}
				double dx = player.getX() - (c[3] + 0.5), dz = player.getZ() - (c[5] + 0.5);
				if (dx * dx + dz * dz > 9) { msg("§cKiste nicht erreichbar."); stopMining(); return; }
				BlockPos chest = new BlockPos(c[0], c[1], c[2]);
				mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND,
						new BlockHitResult(Vec3.atCenterOf(chest), Direction.UP, chest, false));
				tripStep = TripStep.OPEN;
				tripTicks = 0;
			}
			case OPEN -> {
				if (player.containerMenu != player.inventoryMenu) {
					tripStep = TripStep.MOVE;
					tripTicks = 0;
				} else if (tripTicks > 40) {
					msg("§eKiste ließ sich nicht öffnen – nächste.");
					nextChest(mc, player);
				}
			}
			case MOVE -> {
				AbstractContainerMenu menu = player.containerMenu;
				int containerSlots = menu.slots.size() - 36;
				int moved = 0;
				for (int i = 0; i < menu.slots.size() && moved < 3; i++) {
					boolean playerSlot = i >= containerSlots;
					if (trip == TripType.DEPOSIT && !playerSlot) continue;
					if (trip == TripType.FETCH && (playerSlot || freeSlots(player) <= 1)) continue;
					if (tripTried.contains(i)) continue;
					ItemStack s = menu.slots.get(i).getItem();
					if (s.isEmpty()) continue;
					if (trip == TripType.DEPOSIT && keepItem(s)) continue;
					if (trip == TripType.FETCH && !(s.getItem() instanceof BlockItem)) continue;
					tripTried.add(i);
					mc.gameMode.handleContainerInput(menu.containerId, i, 0, ContainerInput.QUICK_MOVE, player);
					moved++;
				}
				tripMoved += moved;
				if (moved == 0) nextChest(mc, player);
			}
		}
	}

	private static void nextChest(Minecraft mc, LocalPlayer player) {
		mc.gui.setScreen(null); // Kiste schließen
		boolean done = trip == TripType.DEPOSIT ? freeSlots(player) > 4 : freeSlots(player) <= 1;
		tripIndex++;
		if (!done && tripIndex < tripChests.size()) {
			goToChest();
			return;
		}
		TripType was = trip;
		trip = TripType.NONE;
		if (was == TripType.DEPOSIT && freeSlots(player) == 0) {
			msg("§cAlle Lagerkisten sind voll – gestoppt.");
			stopMining();
			return;
		}
		if (was == TripType.FETCH && tripMoved == 0) {
			msg("§cIn den Materialkisten war nichts Passendes – gestoppt.");
			stopMining();
			return;
		}
		msg(was == TripType.DEPOSIT ? "Eingelagert – weiter geht's." : "Material geholt – weiter geht's.");
		if (restart != null) restart.getAsBoolean();
		startedTick = tick;
	}

	private static boolean keepItem(ItemStack s) {
		String n = itemName(s);
		if (s.getItem().components().has(DataComponents.FOOD)) return true;
		if (s.getItem().components().has(DataComponents.TOOL)) return true;
		if (n.endsWith("_sword") || n.endsWith("_helmet") || n.endsWith("_chestplate") || n.endsWith("_leggings")
				|| n.endsWith("_boots") || n.equals("shield") || n.equals("totem_of_undying") || n.equals("elytra")
				|| n.equals("bow") || n.equals("crossbow") || n.equals("trident") || n.equals("mace")
				|| n.equals("torch")) return true;
		if (job == Job.TREES && n.endsWith("_sapling")) return true;
		if (job == Job.FARM && (n.endsWith("_seeds") || n.equals("carrot") || n.equals("potato")
				|| n.equals("nether_wart"))) return true;
		return false;
	}

	// =====================================================================
	// Auto-Essen
	// =====================================================================

	private static final Set<String> BAD_FOOD = Set.of("rotten_flesh", "spider_eye", "poisonous_potato",
			"pufferfish", "chorus_fruit", "suspicious_stew");

	private static boolean startEating(Minecraft mc, LocalPlayer player) {
		for (int i = 0; i < 9; i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (!s.isEmpty() && s.getItem().components().has(DataComponents.FOOD) && !BAD_FOOD.contains(itemName(s))) {
				BaritoneBridge.execute("pause");
				prevSlot = player.getInventory().getSelectedSlot();
				player.getInventory().setSelectedSlot(i);
				mc.options.keyUse.setDown(true);
				eating = true;
				eatTicks = 0;
				return true;
			}
		}
		if (player.getFoodData().getFoodLevel() <= 6 && tick % 400 == 0) {
			msg("§eHunger! Leg Essen in die Hotbar (Plätze 1–9), dann isst der Bot selbst.");
		}
		return false;
	}

	private static void tickEating(Minecraft mc, LocalPlayer player) {
		eatTicks++;
		ItemStack hand = player.getMainHandItem();
		boolean food = !hand.isEmpty() && hand.getItem().components().has(DataComponents.FOOD);
		if (player.getFoodData().getFoodLevel() >= 20 || eatTicks > 80 || !food) {
			stopEating(mc, player);
			if (!paused) BaritoneBridge.execute("resume");
		}
	}

	private static void stopEating(Minecraft mc, LocalPlayer player) {
		mc.options.keyUse.setDown(false);
		player.getInventory().setSelectedSlot(prevSlot);
		eating = false;
	}

	// =====================================================================
	// Kisten & Wegpunkte verwalten
	// =====================================================================

	/** Kiste eintragen, auf die der Spieler gerade schaut. Gespeichert wird auch, wo er steht. */
	public static void addChest(boolean material) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null) return;
		if (!(mc.hitResult instanceof BlockHitResult bhr) || mc.hitResult.getType() != HitResult.Type.BLOCK) {
			msg("§eSchau beim Klicken direkt auf eine Kiste (Panel schließen, hinschauen, M, Knopf).");
			return;
		}
		BlockPos pos = bhr.getBlockPos();
		String name = blockName(mc, pos);
		if (!name.contains("chest") && !name.contains("barrel")) {
			msg("§eDas ist keine Kiste/Fass, sondern " + name + ".");
			return;
		}
		int[] c = {pos.getX(), pos.getY(), pos.getZ(),
				(int) Math.floor(p.getX()), (int) Math.floor(p.getY()), (int) Math.floor(p.getZ())};
		(material ? materialChests : storageChests).add(c);
		saveConfig();
		msg("§a" + (material ? "Materialkiste" : "Lagerkiste") + " gespeichert (" + pos.getX() + " " + pos.getY() + " " + pos.getZ() + ").");
	}

	public static void clearChests() {
		storageChests.clear();
		materialChests.clear();
		saveConfig();
		msg("Alle Kisten entfernt.");
	}

	public static String addWaypoint() {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return null;
		int n = waypoints.size() + 1;
		while (waypoints.containsKey("WP" + n)) n++;
		String name = "WP" + n;
		waypoints.put(name, new int[]{(int) Math.floor(p.getX()), (int) Math.floor(p.getY()), (int) Math.floor(p.getZ())});
		saveConfig();
		msg("§aWegpunkt " + name + " gespeichert. (Umbenennen in config/minebot.properties)");
		return name;
	}

	public static void deleteWaypoint(String name) {
		if (waypoints.remove(name) != null) {
			saveConfig();
			msg("Wegpunkt " + name + " gelöscht.");
		}
	}

	public static String statsText() {
		long sec = statTicks / 20;
		long perHour = sec > 0 ? statBlocks * 3600 / sec : 0;
		return statBlocks + " Blöcke | " + perHour + "/h | " + (sec / 3600) + "h " + (sec / 60 % 60) + "m";
	}

	public static void resetStats() {
		statBlocks = 0;
		statTicks = 0;
	}

	// =====================================================================
	// Plot-Hilfen
	// =====================================================================

	public static void setCorner(int which) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return;
		int[] c = {(int) Math.floor(p.getX()), (int) Math.floor(p.getY()), (int) Math.floor(p.getZ())};
		if (which == 1) corner1 = c; else corner2 = c;
		msg("Ecke " + which + " gesetzt: " + c[0] + " " + c[1] + " " + c[2]);
	}

	/** Y der obersten Bodenschicht (unter den Füßen an den Ecken). */
	private static int groundY() {
		return Math.min(corner1[1], corner2[1]) - 1;
	}

	/** Plot-Box für Abbauen: 30 über dem Boden bis "Tiefe" darunter. */
	private static int[] plotBox() {
		if (corner1 == null || corner2 == null) {
			msg("§cErst beide Plot-Ecken setzen (an die Ecken stellen und Knopf drücken).");
			return null;
		}
		int top = Math.max(corner1[1], corner2[1]) + 30;
		int depth = DEPTHS[depthIndex];
		int bottom = depth == 0 ? intConfig("plotUntergrenze", -63) : Math.min(corner1[1], corner2[1]) - depth;
		return new int[]{Math.min(corner1[0], corner2[0]), bottom, Math.min(corner1[2], corner2[2]),
				Math.max(corner1[0], corner2[0]), top, Math.max(corner1[2], corner2[2])};
	}

	private static boolean selectBox(int[] b) {
		BaritoneBridge.execute("sel clear");
		BaritoneBridge.execute("sel pos1 " + b[0] + " " + b[4] + " " + b[2]);
		return BaritoneBridge.execute("sel pos2 " + b[3] + " " + b[1] + " " + b[5]);
	}

	// =====================================================================
	// Kleinkram
	// =====================================================================

	private static final String[] PICKAXE_BLOCKS = {"ore", "stone", "deepslate", "obsidian", "debris", "netherrack",
			"basalt", "terracotta", "calcite", "tuff", "granite", "diorite", "andesite", "prismarine", "amethyst",
			"dripstone", "magma"};

	private static boolean needsPickaxe(String[] blocks) {
		if (blocks.length == 0) return true;
		for (String b : blocks) for (String k : PICKAXE_BLOCKS) if (b.contains(k)) return true;
		return false;
	}

	private static boolean hasUsablePickaxe(LocalPlayer p) {
		int rest = intConfig("werkzeugRest", 10);
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (!s.isEmpty() && itemName(s).endsWith("_pickaxe")
					&& (!s.isDamageableItem() || s.getMaxDamage() - s.getDamageValue() > rest)) return true;
		}
		return false;
	}

	static int freeSlots(LocalPlayer p) {
		int free = 0;
		for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i).isEmpty()) free++;
		return free;
	}

	private static int countItem(LocalPlayer p, String name) {
		int n = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (!s.isEmpty() && itemName(s).equals(name)) n += s.getCount();
		}
		return n;
	}

	private static String itemName(ItemStack s) {
		return BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
	}

	private static String blockName(Minecraft mc, BlockPos pos) {
		if (mc.level == null) return "";
		return BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(pos).getBlock()).getPath();
	}

	public static void sendServerCommand(String command) {
		if (command == null || command.isBlank()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.getConnection() == null) return;
		mc.getConnection().sendCommand(command.startsWith("/") ? command.substring(1) : command);
	}

	public static void msg(String text) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p != null) p.sendSystemMessage(Component.literal("§6[MineBot]§r " + text));
	}

	// =====================================================================
	// Config: .minecraft/config/minebot.properties
	// =====================================================================

	private static Path configPath() {
		return FabricLoader.getInstance().getConfigDir().resolve("minebot.properties");
	}

	private static void loadConfig() {
		CONFIG.setProperty("farmwelt", "warp farmwelt");
		CONFIG.setProperty("nether", "warp nether");
		CONFIG.setProperty("heim", "home");
		CONFIG.setProperty("minLeben", "8");
		CONFIG.setProperty("essenAb", "14");
		CONFIG.setProperty("werkzeugRest", "10");
		CONFIG.setProperty("farmRadius", "30");
		CONFIG.setProperty("baumWarteSek", "300");
		CONFIG.setProperty("baumSammelSek", "60");
		CONFIG.setProperty("heimBeiVollemInventar", "true");
		CONFIG.setProperty("plotUntergrenze", "-63");

		Path p = configPath();
		try {
			if (Files.exists(p)) {
				try (Reader r = Files.newBufferedReader(p)) { CONFIG.load(r); }
			}
		} catch (IOException e) {
			System.err.println("[MineBot] Config-Fehler: " + e.getMessage());
		}

		legit = Boolean.parseBoolean(CONFIG.getProperty("legit", "false"));
		autoEat = Boolean.parseBoolean(CONFIG.getProperty("autoEssen", "true"));
		toolSaver = Boolean.parseBoolean(CONFIG.getProperty("werkzeugSchutz", "true"));
		parseChests(CONFIG.getProperty("lagerkisten", ""), storageChests);
		parseChests(CONFIG.getProperty("materialkisten", ""), materialChests);
		for (String key : CONFIG.stringPropertyNames()) {
			if (!key.startsWith("wegpunkt.")) continue;
			String[] v = CONFIG.getProperty(key).split(",");
			try {
				waypoints.put(key.substring(9), new int[]{Integer.parseInt(v[0].trim()), Integer.parseInt(v[1].trim()), Integer.parseInt(v[2].trim())});
			} catch (Exception ignored) {}
		}
		saveConfig();
	}

	public static void saveConfig() {
		CONFIG.setProperty("legit", "" + legit);
		CONFIG.setProperty("autoEssen", "" + autoEat);
		CONFIG.setProperty("werkzeugSchutz", "" + toolSaver);
		CONFIG.setProperty("lagerkisten", chestsToString(storageChests));
		CONFIG.setProperty("materialkisten", chestsToString(materialChests));
		CONFIG.stringPropertyNames().stream().filter(k -> k.startsWith("wegpunkt.")).toList().forEach(CONFIG::remove);
		waypoints.forEach((n, v) -> CONFIG.setProperty("wegpunkt." + n, v[0] + "," + v[1] + "," + v[2]));
		try (Writer w = Files.newBufferedWriter(configPath())) {
			CONFIG.store(w, "MineBot - Befehle deines Servers (ohne /), Kisten, Wegpunkte (wegpunkt.Name=x,y,z)");
		} catch (IOException e) {
			System.err.println("[MineBot] Config-Fehler: " + e.getMessage());
		}
	}

	private static void parseChests(String s, List<int[]> out) {
		for (String part : s.split(";")) {
			String[] v = part.split(",");
			if (v.length != 6) continue;
			try {
				int[] c = new int[6];
				for (int i = 0; i < 6; i++) c[i] = Integer.parseInt(v[i].trim());
				out.add(c);
			} catch (NumberFormatException ignored) {}
		}
	}

	private static String chestsToString(List<int[]> chests) {
		StringBuilder sb = new StringBuilder();
		for (int[] c : chests) {
			if (!sb.isEmpty()) sb.append(';');
			sb.append(c[0]).append(',').append(c[1]).append(',').append(c[2]).append(',')
					.append(c[3]).append(',').append(c[4]).append(',').append(c[5]);
		}
		return sb.toString();
	}

	static int intConfig(String key, int def) {
		try { return Integer.parseInt(CONFIG.getProperty(key, "" + def).trim()); }
		catch (NumberFormatException e) { return def; }
	}
}
