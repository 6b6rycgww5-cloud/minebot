package de.minebot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/** Auto-Builder: Schematic aus .minecraft/schematics auswählen und von Baritone bauen lassen. */
public class BuildScreen extends Screen {
	private static final int PER_PAGE = 10; // 2 Spalten x 5 Zeilen
	private static int page = 0;
	private static String selected = null;
	private static boolean atCorner = false; // false = an meiner Position, true = an Plot-Ecke 1

	private final List<String> files = new ArrayList<>();
	private final List<Button> fileButtons = new ArrayList<>();
	private final List<String> pageFiles = new ArrayList<>();
	private Button statusButton, posButton;

	public BuildScreen() {
		super(Component.literal("MineBot – Bauen"));
	}

	static Path schematicsDir() {
		return FabricLoader.getInstance().getGameDir().resolve("schematics");
	}

	private void loadFiles() {
		files.clear();
		Path dir = schematicsDir();
		try {
			Files.createDirectories(dir);
			try (Stream<Path> s = Files.list(dir)) {
				s.map(p -> p.getFileName().toString())
						.filter(n -> n.endsWith(".litematic") || n.endsWith(".schem") || n.endsWith(".schematic"))
						.sorted(String.CASE_INSENSITIVE_ORDER)
						.forEach(files::add);
			}
		} catch (IOException e) {
			MineBotClient.msg("§cSchematics-Ordner nicht lesbar: " + e.getMessage());
		}
	}

	@Override
	protected void init() {
		loadFiles();
		fileButtons.clear();
		pageFiles.clear();

		final int bw = 76, bh = 20, gap = 4, wide = bw * 2 + gap;
		final int totalW = 4 * bw + 3 * gap;
		final int left = this.width / 2 - totalW / 2;
		int y = Math.max(4, this.height / 2 - 130);

		statusButton = addRenderableWidget(Button.builder(Component.literal(""), b -> {})
				.pos(left, y).size(totalW, bh).build());
		statusButton.active = false;
		y += bh + 8;

		// Dateiliste
		int pages = Math.max(1, (files.size() + PER_PAGE - 1) / PER_PAGE);
		if (page >= pages) page = 0;
		int from = page * PER_PAGE, to = Math.min(files.size(), from + PER_PAGE);
		for (int i = from; i < to; i++) {
			String name = files.get(i);
			int idx = i - from, col = idx % 2, row = idx / 2;
			boolean ok = !name.contains(" ");
			Button b = addRenderableWidget(Button.builder(Component.literal(shorten(name)), btn -> {
				selected = name;
				refreshLabels();
			}).pos(left + col * (wide + gap), y + row * (bh + gap)).size(wide, bh).build());
			b.active = ok; // Baritone kann keine Dateinamen mit Leerzeichen laden
			fileButtons.add(b);
			pageFiles.add(name);
		}
		y += (PER_PAGE / 2) * (bh + gap) + 6;

		// Seite / Neu laden / Ordner-Info
		addRenderableWidget(Button.builder(Component.literal("◂ " + (page + 1) + "/" + pages + " ▸"), btn -> {
			page = (page + 1) % pages;
			reopen();
		}).pos(left, y).size(bw, bh).build());
		addRenderableWidget(Button.builder(Component.literal("↻ Neu laden"), btn -> reopen())
				.pos(left + (bw + gap), y).size(bw, bh).build());
		addRenderableWidget(Button.builder(Component.literal("Wo ist der Ordner?"), btn ->
				MineBotClient.msg("Schematics hier hineinlegen: §e" + schematicsDir().toAbsolutePath()))
				.pos(left + 2 * (bw + gap), y).size(wide, bh).build());
		y += bh + gap;

		// Position
		posButton = addRenderableWidget(Button.builder(Component.literal(""), btn -> {
			atCorner = !atCorner;
			refreshLabels();
		}).pos(left, y).size(wide, bh).build());
		addRenderableWidget(Button.builder(Component.literal("Litematica-Platzierung"), btn -> {
			MineBotClient.startLitematica();
			this.onClose();
		}).pos(left + 2 * (bw + gap), y).size(wide, bh).build());
		y += bh + gap;

		// Start / Pause / Stop
		addRenderableWidget(Button.builder(Component.literal("§a▶ Bauen"), btn -> {
			startSelected();
		}).pos(left, y).size(wide, bh).build());
		addRenderableWidget(Button.builder(Component.literal("⏸ Pause/Weiter"), btn -> {
			MineBotClient.togglePause();
			refreshLabels();
		}).pos(left + 2 * (bw + gap), y).size(bw, bh).build());
		addRenderableWidget(Button.builder(Component.literal("§c■ Stop"), btn -> {
			MineBotClient.stopMining();
			MineBotClient.msg("Gestoppt.");
			refreshLabels();
		}).pos(left + 3 * (bw + gap), y).size(bw, bh).build());
		y += bh + gap;

		addRenderableWidget(Button.builder(Component.literal("← Zurück zum Abbauen"), btn ->
				this.minecraft.gui.setScreen(new MinePanelScreen()))
				.pos(left, y).size(wide, bh).build());
		addRenderableWidget(Button.builder(Component.literal("Schließen"), btn -> this.onClose())
				.pos(left + 2 * (bw + gap), y).size(wide, bh).build());

		refreshLabels();
	}

	private void startSelected() {
		if (selected == null) {
			MineBotClient.msg("§eErst eine Schematic auswählen.");
			return;
		}
		int x, y, z;
		if (atCorner) {
			if (MineBotClient.corner1 == null) {
				MineBotClient.msg("§eEcke 1 ist nicht gesetzt (im Abbau-Panel).");
				return;
			}
			x = MineBotClient.corner1[0];
			y = MineBotClient.corner1[1];
			z = MineBotClient.corner1[2];
		} else {
			LocalPlayer p = Minecraft.getInstance().player;
			if (p == null) return;
			x = (int) Math.floor(p.getX());
			y = (int) Math.floor(p.getY());
			z = (int) Math.floor(p.getZ());
		}
		MineBotClient.startBuild(selected, x, y, z);
		this.onClose();
	}

	private void reopen() {
		this.minecraft.gui.setScreen(new BuildScreen());
	}

	private static String shorten(String n) {
		return n.length() > 22 ? n.substring(0, 20) + "…" : n;
	}

	private void refreshLabels() {
		for (int i = 0; i < pageFiles.size(); i++) {
			String n = pageFiles.get(i);
			String label = shorten(n);
			if (n.contains(" ")) label = "§7" + label + " (umbenennen)";
			else if (n.equals(selected)) label = "§e» " + label + " «";
			fileButtons.get(i).setMessage(Component.literal(label));
		}
		posButton.setMessage(Component.literal(atCorner ? "Ort: Plot-Ecke 1" : "Ort: wo ich stehe"));

		String status;
		if (MineBotClient.building) {
			status = (MineBotClient.paused ? "§ePausiert: " : "§aBaut: ") + MineBotClient.currentLabel;
		} else if (files.isEmpty()) {
			status = "§eKeine Schematics – \"Wo ist der Ordner?\" drücken";
		} else {
			status = "Schematic wählen, dann Bauen";
		}
		statusButton.setMessage(Component.literal(status));
	}

	public boolean isPauseScreen() {
		return false;
	}
}
