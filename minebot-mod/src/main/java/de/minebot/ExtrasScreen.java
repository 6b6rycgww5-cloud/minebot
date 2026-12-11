package de.minebot;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Extras: Farmen, Plot-Werkzeuge, Kisten, Wegpunkte, Schalter, Statistik. */
public class ExtrasScreen extends Screen {
	private static int wpIndex = 0;

	private Button statusButton, legitBtn, eatBtn, toolBtn, chestInfoBtn, wpBtn, statBtn;

	public ExtrasScreen() {
		super(Component.literal("MineBot – Extras"));
	}

	@Override
	protected void init() {
		final int bw = 76, bh = 20, gap = 4, wide = bw * 2 + gap;
		final int totalW = 4 * bw + 3 * gap;
		final int left = this.width / 2 - totalW / 2;
		int y = Math.max(4, this.height / 2 - 130);

		statusButton = addRenderableWidget(Button.builder(Component.literal(""), b -> {})
				.pos(left, y).size(totalW, bh).build());
		statusButton.active = false;
		y += bh + 8;

		// --- Farmen ---
		row(left, y, bw, gap, bh,
				btn("Feld-Farm", () -> { MineBotClient.startFieldFarm(); onClose(); }),
				btn("Baumfarm", () -> { MineBotClient.startTreeFarm(); onClose(); }),
				btn("Items sammeln", () -> { MineBotClient.startPickup(); onClose(); }),
				btn("§c■ Stop", () -> { MineBotClient.stopMining(); MineBotClient.msg("Gestoppt."); refreshLabels(); }));
		y += bh + gap;

		// --- Plot-Werkzeuge (nutzen das im Abbau-Panel gewählte Material) ---
		addRenderableWidget(Button.builder(Component.literal("Plot einebnen"), b -> {
			MineBotClient.startFlatten(MinePanelScreen.selectedBlock());
			onClose();
		}).pos(left, y).size(bw, bh).build());
		addRenderableWidget(Button.builder(Component.literal("Boden ersetzen"), b -> {
			MineBotClient.startFloor(MinePanelScreen.selectedBlock());
			onClose();
		}).pos(left + (bw + gap), y).size(bw, bh).build());
		Button mat = addRenderableWidget(Button.builder(Component.literal("Block: " + MinePanelScreen.selectedBlock()), b -> {})
				.pos(left + 2 * (bw + gap), y).size(wide, bh).build());
		mat.active = false;
		y += bh + gap;

		// --- Schalter ---
		legitBtn = addRenderableWidget(Button.builder(Component.literal(""), b -> {
			MineBotClient.legit = !MineBotClient.legit;
			MineBotClient.saveConfig();
			refreshLabels();
		}).pos(left, y).size(bw, bh).build());
		eatBtn = addRenderableWidget(Button.builder(Component.literal(""), b -> {
			MineBotClient.autoEat = !MineBotClient.autoEat;
			MineBotClient.saveConfig();
			refreshLabels();
		}).pos(left + (bw + gap), y).size(bw, bh).build());
		toolBtn = addRenderableWidget(Button.builder(Component.literal(""), b -> {
			MineBotClient.toolSaver = !MineBotClient.toolSaver;
			MineBotClient.saveConfig();
			refreshLabels();
		}).pos(left + 2 * (bw + gap), y).size(wide, bh).build());
		y += bh + gap;

		// --- Kisten ---
		row(left, y, bw, gap, bh,
				btn("+ Lagerkiste", () -> { MineBotClient.addChest(false); refreshLabels(); }),
				btn("+ Materialkiste", () -> { MineBotClient.addChest(true); refreshLabels(); }),
				null,
				btn("Kisten löschen", () -> { MineBotClient.clearChests(); refreshLabels(); }));
		chestInfoBtn = addRenderableWidget(Button.builder(Component.literal(""), b -> {})
				.pos(left + 2 * (bw + gap), y).size(bw, bh).build());
		chestInfoBtn.active = false;
		y += bh + gap;

		// --- Wegpunkte ---
		addRenderableWidget(Button.builder(Component.literal("+ Wegpunkt hier"), b -> {
			MineBotClient.addWaypoint();
			wpIndex = MineBotClient.waypoints.size() - 1;
			refreshLabels();
		}).pos(left, y).size(bw, bh).build());
		wpBtn = addRenderableWidget(Button.builder(Component.literal(""), b -> {
			int n = MineBotClient.waypoints.size();
			if (n > 0) wpIndex = (wpIndex + 1) % n;
			refreshLabels();
		}).pos(left + (bw + gap), y).size(bw, bh).build());
		addRenderableWidget(Button.builder(Component.literal("→ Hinlaufen"), b -> {
			String wp = currentWaypoint();
			if (wp != null) { MineBotClient.gotoWaypoint(wp); onClose(); }
		}).pos(left + 2 * (bw + gap), y).size(bw, bh).build());
		addRenderableWidget(Button.builder(Component.literal("Löschen"), b -> {
			String wp = currentWaypoint();
			if (wp != null) MineBotClient.deleteWaypoint(wp);
			wpIndex = 0;
			refreshLabels();
		}).pos(left + 3 * (bw + gap), y).size(bw, bh).build());
		y += bh + gap;

		// --- Statistik ---
		statBtn = addRenderableWidget(Button.builder(Component.literal(""), b -> {})
				.pos(left, y).size(wide + gap + bw, bh).build());
		statBtn.active = false;
		addRenderableWidget(Button.builder(Component.literal("Stat. reset"), b -> {
			MineBotClient.resetStats();
			refreshLabels();
		}).pos(left + 3 * (bw + gap), y).size(bw, bh).build());
		y += bh + gap;

		// --- Navigation ---
		addRenderableWidget(Button.builder(Component.literal("← Zurück"), b ->
				this.minecraft.gui.setScreen(new MinePanelScreen()))
				.pos(left, y).size(wide, bh).build());
		addRenderableWidget(Button.builder(Component.literal("Schließen"), b -> onClose())
				.pos(left + 2 * (bw + gap), y).size(wide, bh).build());

		refreshLabels();
	}

	private record Btn(String label, Runnable action) {}

	private static Btn btn(String label, Runnable action) {
		return new Btn(label, action);
	}

	private void row(int left, int y, int bw, int gap, int bh, Btn... btns) {
		for (int i = 0; i < btns.length; i++) {
			Btn b = btns[i];
			if (b == null) continue;
			addRenderableWidget(Button.builder(Component.literal(b.label()), x -> b.action().run())
					.pos(left + i * (bw + gap), y).size(bw, bh).build());
		}
	}

	private String currentWaypoint() {
		List<String> names = new ArrayList<>(MineBotClient.waypoints.keySet());
		if (names.isEmpty()) return null;
		if (wpIndex >= names.size()) wpIndex = 0;
		return names.get(wpIndex);
	}

	private void refreshLabels() {
		legitBtn.setMessage(Component.literal(MineBotClient.legit ? "§aLegit: AN" : "Legit: AUS"));
		eatBtn.setMessage(Component.literal(MineBotClient.autoEat ? "§aAuto-Essen: AN" : "Auto-Essen: AUS"));
		toolBtn.setMessage(Component.literal(MineBotClient.toolSaver ? "§aWerkzeugschutz: AN" : "Werkzeugschutz: AUS"));
		chestInfoBtn.setMessage(Component.literal("L:" + MineBotClient.storageChests.size()
				+ " M:" + MineBotClient.materialChests.size()));
		String wp = currentWaypoint();
		wpBtn.setMessage(Component.literal(wp == null ? "(keine)" : "◂ " + wp + " ▸"));
		statBtn.setMessage(Component.literal("Statistik: " + MineBotClient.statsText()));

		String status = MineBotClient.active
				? (MineBotClient.paused ? "§ePausiert: " : "§aAktiv: ") + MineBotClient.currentLabel
				: "Extras – Kiste anschauen, dann Kisten-Knopf";
		statusButton.setMessage(Component.literal(status));
	}

	public boolean isPauseScreen() {
		return false;
	}
}
