package com.friendsystemmod.gui;

import com.friendsystemmod.config.ModConfig;
import com.friendsystemmod.friends.FriendManager;
import com.friendsystemmod.input.InputHandler;
import com.friendsystemmod.pings.PingManager;
import com.friendsystemmod.render.HudOverlayRenderer;
import com.friendsystemmod.render.UiRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.*;

public class FriendSystemScreen extends Screen {
    private static final int BASE_W = 330;
    private static final int BASE_H = 205;

    private enum Tab {
        FRIENDS("Друзья"), HUD("HUD"), PINGS("Метки"), THEMES("Цвет");
        final String title;
        Tab(String title) { this.title = title; }
    }

    private record ClickRegion(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) { return mx >= x && mx <= x + w && my >= y && my <= y + h; }
    }

    private enum ActiveSlider {
        NONE, MENU_SCALE, HUD_SCALE, HUD_OPACITY, PING_LIFETIME, MARKER_DISTANCE, CUSTOM_HUE
    }

    private final ModConfig config;
    private final FriendManager friendManager;
    private final PingManager pingManager;
    private final HudOverlayRenderer hudRenderer;

    private Tab currentTab = Tab.FRIENDS;
    private TextFieldWidget friendInput;
    private final List<ClickRegion> clickRegions = new ArrayList<>();
    private final Map<String, Float> toggleAnimations = new HashMap<>();
    private final Map<String, Float> hoverAnimations = new HashMap<>();

    private ActiveSlider draggingSlider = ActiveSlider.NONE;
    private int sliderX, sliderW;
    private boolean resizingMenu = false;
    private boolean draggingSquadHud = false;
    private int dragOffsetX = 0, dragOffsetY = 0;

    private float openAnim = 0.0f;
    private float tabUnderlinePos = 0.0f;
    private float tabContentAnim = 1.0f;
    private float pulsePhase = 0.0f;
    private int scrollOffset = 0;
    private float smoothScrollOffset = 0.0f;
    private int serverScrollOffset = 0;
    private float smoothServerScrollOffset = 0.0f;

    public FriendSystemScreen(ModConfig config, FriendManager friendManager, PingManager pingManager, ToastManager toastManager) {
        super(Text.literal("FriendSystem"));
        this.config = config;
        this.friendManager = friendManager;
        this.pingManager = pingManager;
        this.hudRenderer = new HudOverlayRenderer(config, friendManager, pingManager, toastManager);
    }

    private float easeOutCubic(float t) {
        float c = MathHelper.clamp(t, 0f, 1f);
        return 1f - (float) Math.pow(1f - c, 3);
    }

    private float easeOutBack(float t) {
        float c = MathHelper.clamp(t, 0f, 1f);
        float c1 = 1.45f, c3 = c1 + 1f;
        return 1f + c3 * (float) Math.pow(c - 1f, 3) + c1 * (float) Math.pow(c - 1f, 2);
    }

    private float getHoverAnim(String key, boolean hovered) {
        float prev = hoverAnimations.getOrDefault(key, 0f);
        float target = hovered ? 1f : 0f;
        float next = prev + (target - prev) * 0.28f;
        if (Math.abs(next - target) < 0.01f) next = target;
        hoverAnimations.put(key, next);
        return next;
    }

    private float getEffectiveScale() {
        float maxFitW = (this.width - 16f) / BASE_W;
        float maxFitH = (this.height - 16f) / BASE_H;
        float maxAllowed = Math.max(0.60f, Math.min(1.50f, Math.min(maxFitW, maxFitH)));
        return MathHelper.clamp(config.menuScale, 0.60f, maxAllowed);
    }

    @Override
    protected void init() {
        openAnim = 0.0f;
        tabUnderlinePos = currentTab.ordinal();
        tabContentAnim = 0.0f;
        smoothScrollOffset = scrollOffset;
        smoothServerScrollOffset = serverScrollOffset;
        clearChildren();

        friendInput = new TextFieldWidget(this.textRenderer, 0, 0, 140, 12, Text.literal("Ник"));
        friendInput.setDrawsBackground(false);
        friendInput.setMaxLength(16);
        friendInput.setPlaceholder(Text.literal("Ник игрока..."));
        friendInput.setVisible(currentTab == Tab.FRIENDS);
        addDrawableChild(friendInput);
    }

    @Override
    public void tick() {
        super.tick();
        pulsePhase += 0.14f;
        if (openAnim < 1.0f) openAnim = Math.min(1.0f, openAnim + 0.14f);
        tabUnderlinePos += (currentTab.ordinal() - tabUnderlinePos) * 0.28f;
        if (tabContentAnim < 1.0f) tabContentAnim = Math.min(1.0f, tabContentAnim + 0.16f);
        smoothScrollOffset += (scrollOffset - smoothScrollOffset) * 0.30f;
        smoothServerScrollOffset += (serverScrollOffset - smoothServerScrollOffset) * 0.30f;
    }

    private int rowSlideY(int rowIndex) {
        float delay = Math.min(0.45f, rowIndex * 0.07f);
        float t = MathHelper.clamp((tabContentAnim - delay) / Math.max(0.15f, 1.0f - delay), 0f, 1f);
        return Math.round((1f - easeOutCubic(t)) * 7f);
    }
    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        clickRegions.clear();
        MinecraftClient client = MinecraftClient.getInstance();

        float openEase = easeOutCubic(openAnim);
        float popScale = 0.94f + 0.06f * MathHelper.clamp(easeOutBack(openAnim), 0f, 1.05f);

        int backdropAlpha = Math.round(0x44 * openEase);
        context.fill(0, 0, this.width, this.height, (backdropAlpha << 24));

        float scale = getEffectiveScale() * popScale;
        int scaledW = Math.round(BASE_W * scale);
        int scaledH = Math.round(BASE_H * scale);
        int screenPx = (this.width - scaledW) / 2;
        int screenPy = (this.height - scaledH) / 2 + Math.round((1f - openEase) * 10f);

        int vMouseX = Math.round((mouseX - screenPx) / scale);
        int vMouseY = Math.round((mouseY - screenPy) / scale);

        int accent = config.getAccentColor();
        int bg = 0xF2111318;
        int surface = 0xFF181B22;
        int border = 0xFF262A34;

        context.getMatrices().push();
        context.getMatrices().translate(screenPx, screenPy, 0);
        context.getMatrices().scale(scale, scale, 1.0f);

        UiRenderer.fillRoundedRect(context, 2, 3, BASE_W, BASE_H, 2, 0x40000000);
        context.fill(0, 0, BASE_W, BASE_H, bg);
        UiRenderer.drawRoundedOutline(context, 0, 0, BASE_W, BASE_H, 0, border);

        context.fill(1, 1, BASE_W - 1, 20, surface);
        context.fill(1, 20, BASE_W - 1, 21, border);

        float dotPulse = 0.55f + 0.45f * (float) Math.sin(pulsePhase);
        context.fill(8, 8, 12, 12, UiRenderer.withAlpha(accent, Math.round(0xFF * dotPulse)));

        context.drawTextWithShadow(this.textRenderer, "Friends", 16, 6, 0xFFF3F4F6);
        int onlineCount = countOnlineFriends(client);
        context.drawTextWithShadow(this.textRenderer, onlineCount + "/" + friendManager.getFriends().size(), 56, 6, 0xFF6B7280);

        drawMinimalBtn(context, "win_dec", BASE_W - 45, 3, 13, 14, "-", false, accent, vMouseX, vMouseY, () -> {
            config.menuScale = MathHelper.clamp(config.menuScale - 0.10f, 0.60f, 1.50f);
            config.save();
        });
        drawMinimalBtn(context, "win_inc", BASE_W - 31, 3, 13, 14, "+", false, accent, vMouseX, vMouseY, () -> {
            config.menuScale = MathHelper.clamp(config.menuScale + 0.10f, 0.60f, 1.50f);
            config.save();
        });
        drawMinimalBtn(context, "win_close", BASE_W - 17, 3, 14, 14, "x", false, 0xFFEF4444, vMouseX, vMouseY, this::close);

        int navY = 21, navH = 17;
        context.fill(1, navY, BASE_W - 1, navY + navH, 0xFF13161C);
        context.fill(1, navY + navH, BASE_W - 1, navY + navH + 1, border);

        List<Tab> tabs = Arrays.asList(Tab.values());
        int tabW = (BASE_W - 2) / tabs.size();
        int underlineW = tabW - 16;
        int underlineX = 1 + Math.round(tabUnderlinePos * tabW) + 8;
        context.fill(underlineX, navY + navH - 2, underlineX + underlineW, navY + navH, accent);

        for (int i = 0; i < tabs.size(); i++) {
            Tab tab = tabs.get(i);
            int tx = 1 + i * tabW;
            boolean active = (tab == currentTab);
            boolean hover = vMouseX >= tx && vMouseX <= tx + tabW && vMouseY >= navY && vMouseY <= navY + navH;
            float hAnim = getHoverAnim("tab_" + tab.name(), hover);

            if (hAnim > 0.01f && !active) {
                context.fill(tx + 2, navY + 2, tx + tabW - 2, navY + navH - 2, UiRenderer.withAlpha(0xFFFFFFFF, Math.round(0x14 * hAnim)));
            }

            int col = active ? 0xFFFFFFFF : UiRenderer.lerpColor(0xFF6B7280, 0xFFE5E7EB, hAnim);
            context.drawCenteredTextWithShadow(this.textRenderer, tab.title, tx + tabW / 2, navY + 5 - Math.round(1.0f * hAnim), col);

            clickRegions.add(new ClickRegion(tx, navY, tabW, navH, () -> {
                if (this.currentTab != tab) {
                    this.currentTab = tab;
                    this.scrollOffset = 0;
                    this.smoothScrollOffset = 0;
                    this.serverScrollOffset = 0;
                    this.smoothServerScrollOffset = 0;
                    this.tabContentAnim = 0.0f;
                    this.friendInput.setVisible(tab == Tab.FRIENDS);
                }
            }));
        }

        int contentX = 8, contentY = 44, contentW = BASE_W - 16, contentH = BASE_H - 52;
        if (currentTab == Tab.FRIENDS) {
            renderFriendsTab(context, client, contentX, contentY, contentW, contentH, vMouseX, vMouseY, accent, screenPx, screenPy, scale);
        } else if (currentTab == Tab.HUD) {
            renderHudTab(context, contentX, contentY, contentW, vMouseX, vMouseY, accent);
        } else if (currentTab == Tab.PINGS) {
            renderPingsTab(context, contentX, contentY, contentW, vMouseX, vMouseY, accent);
        } else if (currentTab == Tab.THEMES) {
            renderThemesTab(context, contentX, contentY, contentW, vMouseX, vMouseY, accent);
        }

        int gx = BASE_W - 7, gy = BASE_H - 7;
        boolean gripHover = vMouseX >= gx - 3 && vMouseX <= BASE_W && vMouseY >= gy - 3 && vMouseY <= BASE_H;
        float gripAnim = getHoverAnim("resize_grip", gripHover || resizingMenu);
        int gCol = UiRenderer.lerpColor(0xFF3F4552, accent, gripAnim);
        context.fill(gx + 1, gy + 4, gx + 5, gy + 5, gCol);
        context.fill(gx + 4, gy + 1, gx + 5, gy + 5, gCol);

        context.getMatrices().pop();
        super.render(context, mouseX, mouseY, delta);

        if (config.showSquadHud) {
            hudRenderer.renderSquadHud(context, client, true, screenPx, screenPy, scaledW, scaledH);
        }
    }
    private void renderFriendsTab(DrawContext ctx, MinecraftClient client, int x, int y, int w, int h, int mx, int my, int accent, int screenPx, int screenPy, float scale) {
        int dy0 = rowSlideY(0);
        int inputW = w - 62;
        boolean focused = friendInput.isFocused();
        ctx.fill(x, y + dy0, x + inputW, y + dy0 + 16, 0xFF181B22);
        UiRenderer.drawRoundedOutline(ctx, x, y + dy0, inputW, 16, 0, focused ? accent : 0xFF262A34);

        friendInput.setX(screenPx + Math.round((x + 5) * scale));
        friendInput.setY(screenPy + Math.round((y + dy0 + 4) * scale));
        friendInput.setWidth(Math.max(40, Math.round((inputW - 8) * scale)));

        drawMinimalBtn(ctx, "add_friend", x + inputW + 4, y + dy0, 58, 16, "Добавить", true, accent, mx, my, () -> {
            String target = friendInput.getText().trim();
            if (!target.isEmpty()) {
                friendManager.sendFriendRequest(target);
                friendInput.setText("");
            }
        });

        int dy1 = rowSlideY(1);
        int leftW = (int) (w * 0.57f);
        int rightX = x + leftW + 6;
        int rightW = w - leftW - 6;
        int listY = y + 21 + dy1;
        int listH = h - 21;

        ctx.fill(x, listY, x + leftW, listY + listH, 0xFF151820);
        UiRenderer.drawRoundedOutline(ctx, x, listY, leftW, listH, 0, 0xFF262A34);
        ctx.drawTextWithShadow(this.textRenderer, "Список", x + 6, listY + 4, 0xFF6B7280);

        int clipTop = screenPy + Math.round((listY + 14) * scale);
        int clipBottom = screenPy + Math.round((listY + listH - 2) * scale);
        int clipLeft = screenPx + Math.round((x + 2) * scale);
        int clipRight = screenPx + Math.round((x + leftW - 2) * scale);

        ctx.enableScissor(clipLeft, clipTop, clipRight, clipBottom);
        int totalLeftItems = friendManager.getIncomingRequests().size() + friendManager.getFriends().size();
        if (totalLeftItems <= 5) {
            scrollOffset = 0;
            smoothScrollOffset = 0;
        }
        int rowY = listY + 15 - Math.round(smoothScrollOffset);

        for (String req : new ArrayList<>(friendManager.getIncomingRequests())) {
            boolean rHover = mx >= x + 4 && mx <= x + leftW - 4 && my >= rowY && my <= rowY + 18;
            float rAnim = getHoverAnim("req_" + req, rHover);
            ctx.fill(x + 4, rowY, x + leftW - 4, rowY + 18, UiRenderer.lerpColor(0xFF1E222B, 0xFF262B36, rAnim));
            UiRenderer.drawPlayerHead(ctx, client, req, x + 6, rowY + 3, 12);
            ctx.drawTextWithShadow(this.textRenderer, this.textRenderer.trimToWidth(req, leftW - 72), x + 22, rowY + 5, 0xFFFDE68A);

            if (rowY + 14 >= listY + 14 && rowY <= listY + listH - 2) {
                drawMinimalBtn(ctx, "acc_" + req, x + leftW - 46, rowY + 2, 22, 14, "Да", true, 0xFF10B981, mx, my, () -> friendManager.acceptFriendRequest(req));
                drawMinimalBtn(ctx, "dec_" + req, x + leftW - 22, rowY + 2, 15, 14, "x", false, 0xFFEF4444, mx, my, () -> friendManager.declineFriendRequest(req));
            }
            rowY += 20;
        }

        for (String friend : new ArrayList<>(friendManager.getFriends())) {
            boolean isOnline = isPlayerOnline(client, friend);
            boolean fHover = mx >= x + 4 && mx <= x + leftW - 4 && my >= rowY && my <= rowY + 18;
            float fAnim = getHoverAnim("fr_" + friend, fHover);
            ctx.fill(x + 4, rowY, x + leftW - 4, rowY + 18, UiRenderer.lerpColor(0xFF1A1E26, 0xFF222731, fAnim));
            UiRenderer.drawPlayerHead(ctx, client, friend, x + 6, rowY + 3, 12);
            ctx.drawTextWithShadow(this.textRenderer, this.textRenderer.trimToWidth(friend, leftW - 64), x + 22, rowY + 5, isOnline ? 0xFFF3F4F6 : 0xFF9CA3AF);

            if (rowY + 14 >= listY + 14 && rowY <= listY + listH - 2) {
                drawMinimalBtn(ctx, "rem_" + friend, x + leftW - 36, rowY + 2, 29, 14, "Удал", false, 0xFFEF4444, mx, my, () -> friendManager.removeFriend(friend));
            }
            rowY += 20;
        }

        if (friendManager.getIncomingRequests().isEmpty() && friendManager.getFriends().isEmpty()) {
            ctx.drawCenteredTextWithShadow(this.textRenderer, "Пусто", x + leftW / 2, listY + listH / 2 - 3, 0xFF4B5563);
        }
        ctx.disableScissor();

        ctx.fill(rightX, listY, rightX + rightW, listY + listH, 0xFF151820);
        UiRenderer.drawRoundedOutline(ctx, rightX, listY, rightW, listH, 0, 0xFF262A34);
        ctx.drawTextWithShadow(this.textRenderer, "Сервер", rightX + 6, listY + 4, 0xFF6B7280);

        int rClipLeft = screenPx + Math.round((rightX + 2) * scale);
        int rClipRight = screenPx + Math.round((rightX + rightW - 2) * scale);
        ctx.enableScissor(rClipLeft, clipTop, rClipRight, clipBottom);

        int sY = listY + 15 - Math.round(smoothServerScrollOffset);
        if (client.getNetworkHandler() != null && client.player != null) {
            String selfName = client.player.getName().getString();
            List<PlayerListEntry> players = new ArrayList<>(client.getNetworkHandler().getPlayerList());
            for (PlayerListEntry entry : players) {
                String pName = entry.getProfile().getName();
                if (pName.equalsIgnoreCase(selfName) || friendManager.isFriend(pName)) continue;

                if (sY + 16 >= listY + 12 && sY <= listY + listH) {
                    boolean pHover = mx >= rightX + 4 && mx <= rightX + rightW - 4 && my >= sY && my <= sY + 16;
                    float pAnim = getHoverAnim("srv_" + pName, pHover);
                    ctx.fill(rightX + 4, sY, rightX + rightW - 4, sY + 16, UiRenderer.lerpColor(0xFF1A1E26, 0xFF222731, pAnim));
                    UiRenderer.drawPlayerHead(ctx, client, pName, rightX + 6, sY + 2, 12);
                    String trimmed = this.textRenderer.trimToWidth(pName, rightW - 38);
                    ctx.drawTextWithShadow(this.textRenderer, trimmed, rightX + 21, sY + 4, 0xFFD1D5DB);

                    if (sY + 14 >= listY + 14 && sY <= listY + listH - 2) {
                        drawMinimalBtn(ctx, "inv_" + pName, rightX + rightW - 19, sY + 1, 13, 14, "+", true, accent, mx, my, () -> friendManager.sendFriendRequest(pName));
                    }
                }
                sY += 18;
            }
        }
        ctx.disableScissor();
    }
            for (ClickRegion region : new ArrayList<>(clickRegions)) {
                if (region.contains(vMouseX, vMouseY)) {
                    region.action().run();
                    return true;
                }
            }
            if (config.showSquadHud) {
                int hudW = Math.round(144 * config.hudScale);
                int hudH = Math.max(40, Math.round(72 * config.hudScale));
                if (mouseX >= config.squadHudX - 5 && mouseX <= config.squadHudX + hudW + 5
                        && mouseY >= config.squadHudY - 16 && mouseY <= config.squadHudY + hudH) {
                    draggingSquadHud = true;
                    dragOffsetX = (int) mouseX - config.squadHudX;
                    dragOffsetY = (int) mouseY - config.squadHudY;
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (button == 0) {
            if (resizingMenu) {
                float halfSpanX = Math.abs((float) mouseX - this.width / 2f);
                float halfSpanY = Math.abs((float) mouseY - this.height / 2f);
                config.menuScale = MathHelper.clamp(Math.max((halfSpanX * 2f) / BASE_W, (halfSpanY * 2f) / BASE_H), 0.60f, 1.50f);
                return true;
            }
            if (draggingSlider != ActiveSlider.NONE) {
                float scale = getEffectiveScale();
                int screenPx = (this.width - Math.round(BASE_W * scale)) / 2;
                applySliderAt((mouseX - screenPx) / scale);
                return true;
            }
            if (draggingSquadHud) {
                config.squadHudX = Math.max(6, Math.min(this.width - 70, (int) mouseX - dragOffsetX));
                config.squadHudY = Math.max(22, Math.min(this.height - 28, (int) mouseY - dragOffsetY));
                return true;
            }
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (resizingMenu) { resizingMenu = false; config.save(); return true; }
            if (draggingSlider != ActiveSlider.NONE) { draggingSlider = ActiveSlider.NONE; return true; }
            if (draggingSquadHud) { draggingSquadHud = false; config.save(); return true; }
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (currentTab == Tab.FRIENDS) {
            float scale = getEffectiveScale();
            int screenPx = (this.width - Math.round(BASE_W * scale)) / 2;
            int vMouseX = Math.round((float) ((mouseX - screenPx) / scale));
            int splitX = 8 + (int) ((BASE_W - 16) * 0.57f);

            if (vMouseX >= splitX) {
                serverScrollOffset = Math.max(0, serverScrollOffset - (int) (verticalAmount * 18));
            } else {
                scrollOffset = Math.max(0, scrollOffset - (int) (verticalAmount * 18));
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private boolean isPlayerOnline(MinecraftClient client, String name) {
        if (client.getNetworkHandler() == null) return false;
        return client.getNetworkHandler().getPlayerList().stream().anyMatch(e -> e.getProfile().getName().equalsIgnoreCase(name));
    }

    private int countOnlineFriends(MinecraftClient client) {
        int count = 0;
        for (String f : friendManager.getFriends()) if (isPlayerOnline(client, f)) count++;
        return count;
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}

    @Override
    public boolean shouldPause() { return false; }

    private static float hueFromColor(int rgb) {
        List<Float> hsb = new ArrayList<>();
        for (float v : java.awt.Color.RGBtoHSB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, null)) {
            hsb.add(v);
        }
        return hsb.get(0);
    }

    private static int hsvToRgb(float hueDeg, float sat, float val) {
        return 0xFF000000 | (java.awt.Color.HSBtoRGB(hueDeg / 360f, sat, val) & 0x00FFFFFF);
    }
}
