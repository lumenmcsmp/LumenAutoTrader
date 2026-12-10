package dev.lumenmc.autotrader.client;

import dev.lumenmc.autotrader.net.ActionPayload;
import dev.lumenmc.autotrader.net.PanelPayload;
import dev.lumenmc.ui.dialog.ConfirmDialog;
import dev.lumenmc.ui.dialog.Modal;
import dev.lumenmc.ui.layout.Rect;
import dev.lumenmc.ui.layout.Row;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.lumenmc.ui.widget.Dropdown;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Locale;

/** The LumenUI panel of one auto-trader: switch, speed, and which offer to do. The server owns all state; every click is a request. */
public final class PanelScreen extends Modal {
    private static final int WIDTH = 270;
    private static final int PER_PAGE = 4;
    private static final double[] SECONDS = {0.5, 1, 2, 3, 5, 10, 30, 60};
    private static final int[] TRADES = {1, 2, 4, 8, 16, 32, 64};

    private PanelPayload data;
    private int page;

    private PanelScreen(PanelPayload data) {
        super(Component.translatable("lumenautotrader.panel.title"), null);
        this.data = data;
    }

    /** Opens the panel, or refreshes it when it is already showing this auto-trader. */
    static void show(PanelPayload p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() instanceof PanelScreen s && s.data.pos().equals(p.pos()) && s.data.dim().equals(p.dim())) {
            s.data = p;
            s.rebuildWidgets();
        } else {
            mc.setScreenAndShow(new PanelScreen(p));
        }
    }

    private void send(int action, double decimal, int integer) {
        ClientPlayNetworking.send(new ActionPayload(data.dim(), data.pos(), action, decimal, integer));
    }

    private int rows() {
        return data.offers().size() + 1; // row 0 = any offer
    }

    private int pages() {
        return Math.max(1, (rows() + PER_PAGE - 1) / PER_PAGE);
    }

    @Override
    protected int contentWidth() {
        return WIDTH;
    }

    @Override
    protected int contentHeight() {
        int bh = theme().buttonHeight();
        return 30 + (bh + 4) * 5 + 14 + (bh + 2) * PER_PAGE + 4 + (bh + 4) * 2;
    }

    @Override
    protected void build(Rect c) {
        int bh = theme().buttonHeight();
        int y = c.y() + 30;
        boolean manage = data.canManage();

        Component on = Component.translatable(data.on() ? "lumenautotrader.word.on" : "lumenautotrader.word.off")
                .withColor(data.on() ? palette().positive() : palette().negative());
        Button toggle = addRenderableWidget(Button.builder(Component.translatable("lumenautotrader.panel.power", on),
                b -> send(ActionPayload.TOGGLE, 0, 0)).bounds(c.x(), y, c.w(), bh).build());
        toggle.active = manage;
        y += bh + 4;

        List<Rect> cells = Row.split(new Rect(c.x(), y, c.w(), bh), 2, theme().gap());
        Button every = addRenderableWidget(Dropdown.button(this, cells.get(0).x(), y, cells.get(0).w(), bh,
                Component.translatable("lumenautotrader.panel.every_label"), secondsOptions(), data.intervalOwn(),
                v -> send(ActionPayload.INTERVAL, v, 0)));
        Button per = addRenderableWidget(Dropdown.button(this, cells.get(1).x(), y, cells.get(1).w(), bh,
                Component.translatable("lumenautotrader.panel.per_label"), tradesOptions(), data.tradesOwn(),
                v -> send(ActionPayload.TRADES, 0, v)));
        every.active = manage;
        per.active = manage;
        y += bh + 4;

        Component yes = Component.translatable(data.compress() ? "lumenautotrader.word.on" : "lumenautotrader.word.off")
                .withColor(data.compress() ? palette().positive() : palette().negative());
        Button pack = addRenderableWidget(Button.builder(Component.translatable("lumenautotrader.panel.compress", yes),
                b -> send(ActionPayload.COMPRESS, 0, data.compress() ? 0 : 1)).bounds(c.x(), y, c.w(), bh).build());
        pack.active = manage;
        y += bh + 4;

        // adding chests closes the panel: the player then right clicks the chest in the world
        List<Rect> add1 = Row.split(new Rect(c.x(), y, c.w(), bh), 2, theme().gap());
        addAdd(add1.get(0), y, bh, "lumenautotrader.panel.add_input", ActionPayload.ADD_INPUT, true, manage);
        addAdd(add1.get(1), y, bh, "lumenautotrader.panel.add_output", ActionPayload.ADD_OUTPUT, true, manage);
        y += bh + 4;
        List<Rect> add2 = Row.split(new Rect(c.x(), y, c.w(), bh), 2, theme().gap());
        addAdd(add2.get(0), y, bh, "lumenautotrader.panel.add_shulkers", ActionPayload.ADD_SHULKERS, true, manage);
        addAdd(add2.get(1), y, bh, "lumenautotrader.panel.clear_extras", ActionPayload.CLEAR_EXTRAS, false, manage);
        y += bh + 4 + 14; // the label line is drawn in the render pass

        page = Math.max(0, Math.min(page, pages() - 1));
        for (int i = page * PER_PAGE; i < Math.min(rows(), (page + 1) * PER_PAGE); i++) {
            final int row = i;
            boolean picked = row == 0 ? data.chosen() < 0 : data.chosen() == row - 1;
            Component label = row == 0 ? Component.translatable("lumenautotrader.panel.any") : offerText(data.offers().get(row - 1));
            Button b = Button.builder((picked ? Component.literal("> ").withColor(palette().accent()) : Component.literal("  ")).copy().append(label),
                    x -> send(ActionPayload.TRADE, 0, row)).bounds(c.x() + 20, y, c.w() - 20, bh).build();
            b.active = manage && !picked;
            addRenderableWidget(b);
            y += bh + 2;
        }
        y = c.y() + 30 + (bh + 4) * 5 + 14 + (bh + 2) * PER_PAGE + 4;

        List<Rect> nav = Row.split(new Rect(c.x(), y, c.w(), bh), 3, theme().gap());
        Button prev = addRenderableWidget(Button.builder(Component.literal("<"), b -> { page--; rebuildWidgets(); })
                .bounds(nav.get(0).x(), y, nav.get(0).w(), bh).build());
        prev.active = page > 0;
        Button next = addRenderableWidget(Button.builder(Component.literal(">"), b -> { page++; rebuildWidgets(); })
                .bounds(nav.get(2).x(), y, nav.get(2).w(), bh).build());
        next.active = page < pages() - 1;
        Button pg = addRenderableWidget(Button.builder(Component.literal((page + 1) + "/" + pages()), b -> send(ActionPayload.REFRESH, 0, 0))
                .bounds(nav.get(1).x(), y, nav.get(1).w(), bh).build());
        pg.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("lumenautotrader.panel.refresh")));
        y += bh + 4;

        List<Rect> end = Row.split(new Rect(c.x(), y, c.w(), bh), 2, theme().gap());
        Button remove = addRenderableWidget(Button.builder(Component.translatable("lumenautotrader.panel.remove").withColor(palette().negative()),
                b -> ConfirmDialog.open(this, Component.translatable("lumenautotrader.panel.remove").getString(),
                        Component.translatable("lumenautotrader.panel.remove_confirm").getString(),
                        Component.translatable("lumenautotrader.panel.remove").getString(), true, () -> {
                            send(ActionPayload.REMOVE, 0, 0);
                            minecraft.setScreenAndShow(null);
                        })).bounds(end.get(0).x(), y, end.get(0).w(), bh).build());
        remove.active = manage;
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> close())
                .bounds(end.get(1).x(), y, end.get(1).w(), bh).build());
    }

    private void addAdd(Rect cell, int y, int bh, String key, int action, boolean closes, boolean manage) {
        Button b = addRenderableWidget(Button.builder(Component.translatable(key), x -> {
            send(action, 0, 0);
            if (closes) minecraft.setScreenAndShow(null);
        }).bounds(cell.x(), y, cell.w(), bh).build());
        b.active = manage;
    }

    private Component own(boolean custom) {
        return Component.translatable(custom ? "lumenautotrader.panel.own" : "lumenautotrader.panel.default");
    }

    private static String fmt(double seconds) {
        return seconds == Math.floor(seconds) ? String.valueOf((long) seconds) : String.format(Locale.ROOT, "%.1f", seconds);
    }

    /** Dropdown choices for the seconds between cycles: default (0), the presets the server allows, and the current own value. */
    private List<Dropdown.Option<Double>> secondsOptions() {
        List<Dropdown.Option<Double>> out = new java.util.ArrayList<>();
        out.add(new Dropdown.Option<>(Component.translatable("lumenautotrader.panel.default"), 0.0));
        java.util.TreeSet<Double> set = new java.util.TreeSet<>();
        for (double s : SECONDS) if (s >= data.minInterval()) set.add(s);
        if (data.intervalOwn() > 0) set.add(data.intervalOwn());
        for (double s : set) out.add(new Dropdown.Option<>(Component.literal(fmt(s) + " s"), s));
        return out;
    }

    private List<Dropdown.Option<Integer>> tradesOptions() {
        List<Dropdown.Option<Integer>> out = new java.util.ArrayList<>();
        out.add(new Dropdown.Option<>(Component.translatable("lumenautotrader.panel.default"), 0));
        java.util.TreeSet<Integer> set = new java.util.TreeSet<>();
        for (int t : TRADES) if (t <= data.maxTrades()) set.add(t);
        if (data.tradesOwn() > 0) set.add(data.tradesOwn());
        for (int t : set) out.add(new Dropdown.Option<>(Component.literal(String.valueOf(t)), t));
        return out;
    }

    private Component offerText(PanelPayload.Offer o) {
        String cost = o.costA().getCount() + " " + o.costA().getHoverName().getString()
                + (o.costB().isEmpty() ? "" : " + " + o.costB().getCount() + " " + o.costB().getHoverName().getString());
        Component text = Component.literal(cost + " > " + o.result().getCount() + " " + o.result().getHoverName().getString());
        return o.uses() >= o.maxUses() ? text.copy().withColor(palette().textDim()) : text;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        super.extractRenderState(g, mouseX, mouseY, partial);
        int bh = theme().buttonHeight();
        Rect p = panel();
        int x = p.x() + PAD;
        int top = p.y() + PAD + font.lineHeight + 8;
        String status = Component.translatable("lumenautotrader.status." + data.status().toLowerCase(Locale.ROOT)).getString();
        g.text(font, Component.translatable("lumenautotrader.panel.status", status), x, top, data.on() ? palette().text() : palette().textMuted());
        g.text(font, Component.translatable("lumenautotrader.panel.owner", data.owner().isEmpty() ? "?" : data.owner(), data.traded()), x, top + 11, palette().textMuted());
        g.text(font, Component.translatable("lumenautotrader.panel.chests", data.inChests(), data.outChests(),
                Component.translatable(data.shulkers() ? "lumenautotrader.word.on" : "lumenautotrader.word.off")), x, top + 22, palette().textMuted());
        int labelY = top + 30 + (bh + 4) * 5 + 2;
        Component label = data.villagerFound() ? Component.translatable("lumenautotrader.panel.offers")
                : Component.translatable("lumenautotrader.status.villager_missing");
        g.text(font, label, x, labelY, palette().textMuted());
        int rowY = labelY + 12;
        for (int i = page * PER_PAGE; i < Math.min(rows(), (page + 1) * PER_PAGE); i++) {
            if (i > 0) {
                ItemStack icon = data.offers().get(i - 1).result();
                g.item(icon, x, rowY + 2);
            }
            rowY += bh + 2;
        }
    }
}
