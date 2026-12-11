package de.minebot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class MinePanelScreen extends Screen {
	// Anzeigename -> Blöcke (Baritone-Namen)
	private static final Map<String, String[]> MATERIALS = new LinkedHashMap<>();
	static {
		MATERIALS.put("Diamant", new String[]{"diamond_ore", "deepslate_diamond_ore"});
		MATERIALS.put("Eisen", new String[]{"iron_ore", "deepslate_iron_ore"});
		MATERIALS.put("Gold", new String[]{"gold_ore", "deepslate_gold_ore"});
		MATERIALS.put("Kohle", new String[]{"coal_ore", "deepslate_coal_ore"});
		MATERIALS.put("Kupfer", new String[]{"copper_ore", "deepslate_copper_ore"});
		MATERIALS.put("Redstone", new String[]{"redstone_ore", "deepslate_redstone_ore"});
		MATERIALS.put("Lapis", new String[]{"lapis_ore", "deepslate_lapis_ore"});
		MATERIALS.put("Smaragd", new String[]{"emerald_ore", "deepslate_emerald_ore"});
		MATERIALS.put("Quarz", new String[]{"nether_quartz_ore"});
		MATERIALS.put("Nethergold", new String[]{"nether_gold_ore"});
		MATERIALS.put("Netherit", new String[]{"ancient_debris"});
		MATERIALS.put("Glowstone", new String[]{"glowstone"});
		MATERIALS.put("Obsidian", new String[]{"obsidian"});
		MATERIALS.put("Holz (alle)", new String[]{"oak_log", "birch_log", "spruce_log", "jungle_log",
				"acacia_log", "dark_oak_log", "mangrove_log", "cherry_log", "pale_oak_log"});
		MATERIALS.put("Sand", new String[]{"sand"});
		MATERIALS.put("Kies", new String[]{"gravel"});
		MATERIALS.put("Stein", new String[]{"stone", "deepslate", "cobblestone", "andesite", "diorite", "granite", "tuff"});
		MATERIALS.put("Erde", new String[]{"dirt", "grass_block", "coarse_dirt", "podzol"});
		MATERIALS.put("Netherrack", new String[]{"netherrack"});
		MATERIALS.put("Alles", new String[]{}); // nur im Plot-Modus

		// --- Seite 2: einzelne Holzsorten & Oberfläche ---
		MATERIALS.put("Eiche", new String[]{"oak_log"});
		MATERIALS.put("Birke", new String[]{"birch_log"});
		MATERIALS.put("Fichte", new String[]{"spruce_log"});
		MATERIALS.put("Dschungel", new String[]{"jungle_log"});
		MATERIALS.put("Akazie", new String[]{"acacia_log"});
		MATERIALS.put("Schwarzeiche", new String[]{"dark_oak_log"});
		MATERIALS.put("Mangrove", new String[]{"mangrove_log"});
		MATERIALS.put("Kirsche", new String[]{"cherry_log"});
		MATERIALS.put("Netherholz", new String[]{"crimson_stem", "warped_stem"});
		MATERIALS.put("Laub", new String[]{"oak_leaves", "birch_leaves", "spruce_leaves", "jungle_leaves",
				"acacia_leaves", "dark_oak_leaves", "mangrove_leaves", "cherry_leaves", "azalea_leaves"});
		MATERIALS.put("Roter Sand", new String[]{"red_sand"});
		MATERIALS.put("Ton", new String[]{"clay"});
		MATERIALS.put("Schlamm", new String[]{"mud"});
		MATERIALS.put("Schnee", new String[]{"snow_block", "snow"});
		MATERIALS.put("Eis", new String[]{"ice", "packed_ice", "blue_ice"});
		MATERIALS.put("Terrakotta", new String[]{"terracotta", "white_terracotta", "orange_terracotta",
				"yellow_terracotta", "brown_terracotta", "red_terracotta", "light_gray_terracotta"});
		MATERIALS.put("Kürbis", new String[]{"pumpkin"});
		MATERIALS.put("Melone", new String[]{"melon"});
		MATERIALS.put("Bambus", new String[]{"bamboo"});
		MATERIALS.put("Zuckerrohr", new String[]{"sugar_cane"});

		// --- Seite 3: Nether, End & Bausteine ---
		MATERIALS.put("Seelensand", new String[]{"soul_sand", "soul_soil"});
		MATERIALS.put("Basalt", new String[]{"basalt", "smooth_basalt"});
		MATERIALS.put("Blackstone", new String[]{"blackstone"});
		MATERIALS.put("Magma", new String[]{"magma_block"});
		MATERIALS.put("Warzenblock", new String[]{"nether_wart_block", "warped_wart_block"});
		MATERIALS.put("Shroomlight", new String[]{"shroomlight"});
		MATERIALS.put("Endstein", new String[]{"end_stone"});
		MATERIALS.put("Amethyst", new String[]{"amethyst_block", "amethyst_cluster"});
		MATERIALS.put("Calcit", new String[]{"calcite"});
		MATERIALS.put("Tuffstein", new String[]{"tuff"});
		MATERIALS.put("Granit", new String[]{"granite"});
		MATERIALS.put("Diorit", new String[]{"diorite"});
		MATERIALS.put("Andesit", new String[]{"andesite"});
		MATERIALS.put("Deepslate", new String[]{"deepslate", "cobbled_deepslate"});
		MATERIALS.put("Prismarin", new String[]{"prismarine", "prismarine_bricks", "dark_prismarine"});
		MATERIALS.put("Moos", new String[]{"moss_block"});
		MATERIALS.put("Tropfstein", new String[]{"dripstone_block", "pointed_dripstone"});
		MATERIALS.put("Myzel", new String[]{"mycelium"});
		MATERIALS.put("Sandstein", new String[]{"sandstone", "red_sandstone"});

		// --- Eigene Blöcke aus config/minebot.properties (eigene.Name=block1,block2) ---
		for (String key : MineBotClient.CONFIG.stringPropertyNames()) {
			if (key.startsWith("eigene.")) {
				String[] blocks = MineBotClient.CONFIG.getProperty(key).replace(" ", "").split(",");
				MATERIALS.put("★ " + key.substring(7), blocks);
			}
		}
	}

	private static final int PER_PAGE = 20; // 4 x 5 Knöpfe
	private static int page = 0;

	private static int pageCount() {
		return (MATERIALS.size() + PER_PAGE - 1) / PER_PAGE;
	}

	private static final int[] AMOUNTS = {16, 32, 64, 128, 256, 512, 1000, 0};

	// Auswahl bleibt erhalten, wenn das Panel neu geöffnet wird
	private static String selected = "Diamant";
	private static int amountIndex = 2;

	private final List<Button> materialButtons = new ArrayList<>();
	private final List<String> pageNames = new ArrayList<>();
	private Button statusButton, corner1Btn, corner2Btn, depthBtn, plotBtn;

	/** Für Extras (Einebnen / Boden): erster Block des gewählten Materials. */
	static String selectedBlock() {
		String[] b = MATERIALS.get(selected);
		return (b == null || b.length == 0) ? "dirt" : b[0];
	}

	static String selectedName() {
		return selected;
	}

	public MinePanelScreen() {
		super(Component.literal("MineBot"));
	}

	@Override
	protected void init() {
		materialButtons.clear();

		final int cols = 4, bw = 76, bh = 20, gap = 4;
		final int totalW = cols * bw + (cols - 1) * gap;
		final int left = this.width / 2 - totalW / 2;
		int y = Math.max(4, this.height / 2 - 140);

		// Statuszeile
		statusButton = addRenderableWidget(Button.builder(Component.literal(""), b -> {})
				.pos(left, y).size(totalW, bh).build());
		statusButton.active = false;
		y += bh + 8;

		// Material-Raster (nur aktuelle Seite)
		if (page >= pageCount()) page = 0;
		List<String> names = new ArrayList<>(MATERIALS.keySet());
		int from = page * PER_PAGE, to = Math.min(names.size(), from + PER_PAGE);
		pageNames.clear();
		for (int i = from; i < to; i++) {
			String name = names.get(i);
			int idx = i - from, col = idx % cols, row = idx / cols;
			Button b = addRenderableWidget(Button.builder(Component.literal(name), btn -> {
				selected = name;
				refreshLabels();
			}).pos(left + col * (bw + gap), y + row * (bh + gap)).size(bw, bh).build());
			materialButtons.add(b);
			pageNames.add(name);
		}
		y += (PER_PAGE / cols) * (bh + gap) + 6;

		// Menge + Welten
		Button amountBtn = addRenderableWidget(Button.builder(amountLabel(), btn -> {
			amountIndex = (amountIndex + 1) % AMOUNTS.length;
			btn.setMessage(amountLabel());
		}).pos(left, y).size(bw * 2 + gap, bh).build());

		addRenderableWidget(Button.builder(Component.literal("→ Farmwelt"), btn ->
				MineBotClient.sendServerCommand(MineBotClient.CONFIG.getProperty("farmwelt")))
				.pos(left + 2 * (bw + gap), y).size(bw, bh).build());
		addRenderableWidget(Button.builder(Component.literal("→ Nether"), btn ->
				MineBotClient.sendServerCommand(MineBotClient.CONFIG.getProperty("nether")))
				.pos(left + 3 * (bw + gap), y).size(bw, bh).build());
		y += bh + gap;

		// Plot-Modus: an Ecke stellen -> Knopf; Tiefe; an/aus
		corner1Btn = addRenderableWidget(Button.builder(Component.literal(""), btn -> {
			MineBotClient.setCorner(1);
			refreshLabels();
		}).pos(left, y).size(bw, bh).build());
		corner2Btn = addRenderableWidget(Button.builder(Component.literal(""), btn -> {
			MineBotClient.setCorner(2);
			refreshLabels();
		}).pos(left + (bw + gap), y).size(bw, bh).build());
		depthBtn = addRenderableWidget(Button.builder(Component.literal(""), btn -> {
			MineBotClient.depthIndex = (MineBotClient.depthIndex + 1) % MineBotClient.DEPTHS.length;
			refreshLabels();
		}).pos(left + 2 * (bw + gap), y).size(bw, bh).build());
		plotBtn = addRenderableWidget(Button.builder(Component.literal(""), btn -> {
			MineBotClient.plotMode = !MineBotClient.plotMode;
			refreshLabels();
		}).pos(left + 3 * (bw + gap), y).size(bw, bh).build());
		y += bh + gap;

		// Start / Stop / Heim / Schließen
		addRenderableWidget(Button.builder(Component.literal("§a▶ Start"), btn -> {
			MineBotClient.startMining(selected, MATERIALS.get(selected), AMOUNTS[amountIndex]);
			this.onClose();
		}).pos(left, y).size(bw * 2 + gap, bh).build());
		addRenderableWidget(Button.builder(Component.literal("§c■ Stop"), btn -> {
			MineBotClient.stopMining();
			MineBotClient.msg("Gestoppt.");
			refreshLabels();
		}).pos(left + 2 * (bw + gap), y).size(bw, bh).build());
		addRenderableWidget(Button.builder(Component.literal("⌂ Heim"), btn -> {
			MineBotClient.stopMining();
			MineBotClient.sendServerCommand(MineBotClient.CONFIG.getProperty("heim"));
			this.onClose();
		}).pos(left + 3 * (bw + gap), y).size(bw, bh).build());
		y += bh + gap;

		addRenderableWidget(Button.builder(Component.literal("◂ " + (page + 1) + "/" + pageCount() + " ▸"), btn -> {
			page = (page + 1) % pageCount();
			this.minecraft.gui.setScreen(new MinePanelScreen()); // Panel mit neuer Seite neu aufbauen
		}).pos(left, y).size(bw, bh).build());
		addRenderableWidget(Button.builder(Component.literal("§b⚒ Bauen"), btn ->
				this.minecraft.gui.setScreen(new BuildScreen()))
				.pos(left + (bw + gap), y).size(bw, bh).build());
		addRenderableWidget(Button.builder(Component.literal("§d★ Extras"), btn ->
				this.minecraft.gui.setScreen(new ExtrasScreen()))
				.pos(left + 2 * (bw + gap), y).size(bw, bh).build());
		addRenderableWidget(Button.builder(Component.literal("Schließen"), btn -> this.onClose())
				.pos(left + 3 * (bw + gap), y).size(bw, bh).build());

		refreshLabels();
	}

	private static Component amountLabel() {
		int a = AMOUNTS[amountIndex];
		return Component.literal("Menge: " + (a == 0 ? "unbegrenzt" : a));
	}

	private void refreshLabels() {
		for (int i = 0; i < pageNames.size(); i++) {
			String name = pageNames.get(i);
			materialButtons.get(i).setMessage(Component.literal(
					name.equals(selected) ? "§e» " + name + " «" : name));
		}

		corner1Btn.setMessage(Component.literal((MineBotClient.corner1 != null ? "§a✔ " : "") + "Ecke 1 hier"));
		corner2Btn.setMessage(Component.literal((MineBotClient.corner2 != null ? "§a✔ " : "") + "Ecke 2 hier"));
		int d = MineBotClient.DEPTHS[MineBotClient.depthIndex];
		depthBtn.setMessage(Component.literal("Tiefe: " + (d == 0 ? "ganz" : d)));
		plotBtn.setMessage(Component.literal(MineBotClient.plotMode ? "§aPlot: AN" : "Plot: AUS"));

		String status;
		if (!BaritoneBridge.isAvailable()) {
			status = "§cBaritone fehlt – bitte installieren";
		} else if (MineBotClient.active) {
			status = "§aAktiv: " + MineBotClient.currentLabel
					+ (MineBotClient.currentAmount > 0 ? " (" + MineBotClient.currentAmount + ")" : "");
		} else if (MineBotClient.plotMode) {
			status = (MineBotClient.corner1 != null && MineBotClient.corner2 != null)
					? "§bPlot-Modus – bleibt in deinem Plot"
					: "§ePlot-Modus: erst beide Ecken setzen";
		} else {
			status = "Bereit – wählen, dann Start";
		}
		statusButton.setMessage(Component.literal(status));
	}

	// Spiel läuft weiter, während das Panel offen ist (Singleplayer)
	public boolean isPauseScreen() {
		return false;
	}
}
