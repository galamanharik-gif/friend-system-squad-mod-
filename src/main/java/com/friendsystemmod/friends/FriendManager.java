package com.friendsystemmod.friends;

import com.friendsystemmod.gui.ToastManager;
import com.friendsystemmod.pings.PingManager;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class FriendManager {

    private static final FriendManager INSTANCE = new FriendManager();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final File saveFile;

    private final List<String> friends = new ArrayList<>();
    private final Set<String> incomingRequests = new HashSet<>();
    private final Set<String> outgoingRequests = new HashSet<>();

    private FriendManager() {
        File configDir = FabricLoader.getInstance().getConfigDir().toFile();
        this.saveFile = new File(configDir, "friendsystemmod_friends.json");
        loadFriends();
    }

    public static FriendManager getInstance() {
        return INSTANCE;
    }

    // --- Геттеры для интерфейса (GUI) ---

    public List<String> getFriends() {
        return friends;
    }

    public List<String> getIncomingRequests() {
        return new ArrayList<>(incomingRequests);
    }

    public List<String> getOutgoingRequests() {
        return new ArrayList<>(outgoingRequests);
    }

    public boolean isFriend(String name) {
        if (name == null) return false;
        return friends.stream().anyMatch(f -> f.equalsIgnoreCase(name));
    }

    public boolean hasIncomingRequest(String name) {
        return incomingRequests.stream().anyMatch(r -> r.equalsIgnoreCase(name));
    }

    public boolean hasOutgoingRequest(String name) {
        return outgoingRequests.stream().anyMatch(r -> r.equalsIgnoreCase(name));
    }

    // --- Действия с друзьями и заявками ---

    public void sendFriendRequest(String targetName) {
        if (targetName == null || targetName.isBlank() || isFriend(targetName)) return;

        // Если игрок уже кинул заявку нам — сразу принимаем её автоматически
        if (hasIncomingRequest(targetName)) {
            acceptFriendRequest(targetName);
            return;
        }

        outgoingRequests.add(targetName);
        FriendNetworkHandler.getInstance().sendPacket(targetName, "REQ", "invite");
        ToastManager.show("Заявка отправлена", "Ожидаем ответ от " + targetName);
    }

    public void acceptFriendRequest(String senderName) {
        incomingRequests.removeIf(r -> r.equalsIgnoreCase(senderName));
        addFriendDirect(senderName);
        // Отправляем подтверждение другу, чтобы вы появились у него в списке
        FriendNetworkHandler.getInstance().sendPacket(senderName, "ACC", "accepted");
        ToastManager.show("Друг добавлен", senderName + " теперь в списке друзей");
    }

    public void declineFriendRequest(String senderName) {
        incomingRequests.removeIf(r -> r.equalsIgnoreCase(senderName));
        FriendNetworkHandler.getInstance().sendPacket(senderName, "DENY", "declined");
    }

    public void removeFriend(String friendName) {
        friends.removeIf(f -> f.equalsIgnoreCase(friendName));
        FriendNetworkHandler.getInstance().sendPacket(friendName, "DEL", "removed");
        saveFriends();
    }

    public void addFriendDirect(String name) {
        if (!isFriend(name)) {
            friends.add(name);
            saveFriends();
        }
    }

    // --- Отправка 3D-меток друзьям ---

    public void sendPing(double x, double y, double z, String pingType) {
        for (String friend : friends) {
            String coords = String.format("%.1f;%.1f;%.1f;%s", x, y, z, pingType);
            FriendNetworkHandler.getInstance().sendPacket(friend, "PING", coords);
        }
    }

    // --- Обработка всех входящих пакетов от ChatHudMixin ---

    public void handleIncomingPacket(String type, String sender, String payload) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) return;

        String myName = client.player.getName().getString();
        // Игнорируем собственные сообщения, если сервер дублирует их нам в чат
        if (sender.equalsIgnoreCase(myName)) return;

        switch (type) {
            case "REQ":
                // Если мы уже кидали ему заявку — сразу дружимся
                if (hasOutgoingRequest(sender)) {
                    outgoingRequests.removeIf(r -> r.equalsIgnoreCase(sender));
                    addFriendDirect(sender);
                    FriendNetworkHandler.getInstance().sendPacket(sender, "ACC", "accepted");
                    ToastManager.show("Новый друг!", sender + " теперь ваш друг");
                } else if (!isFriend(sender) && !hasIncomingRequest(sender)) {
                    incomingRequests.add(sender);
                    ToastManager.show("Заявка в друзья", "Игрок " + sender + " хочет добавить вас");
                }
                break;

            case "ACC":
                outgoingRequests.removeIf(r -> r.equalsIgnoreCase(sender));
                if (!isFriend(sender)) {
                    addFriendDirect(sender);
                    ToastManager.show("Заявка принята!", sender + " принял вашу заявку");
                }
                break;

            case "DENY":
                outgoingRequests.removeIf(r -> r.equalsIgnoreCase(sender));
                ToastManager.show("Заявка отклонена", sender + " отклонил запрос");
                break;

            case "DEL":
                friends.removeIf(f -> f.equalsIgnoreCase(sender));
                saveFriends();
                break;

            case "PING":
                String[] parts = payload.split(";");
                if (parts.length >= 3) {
                    try {
                        double x = Double.parseDouble(parts[0].replace(",", "."));
                        double y = Double.parseDouble(parts[1].replace(",", "."));
                        double z = Double.parseDouble(parts[2].replace(",", "."));
                        String pType = parts.length >= 4 ? parts[3] : "DEFAULT";
                        PingManager.getInstance().addRemotePing(sender, x, y, z, pType);
                    } catch (NumberFormatException ignored) {}
                }
                break;
        }
    }

    // --- Сохранение и загрузка списка друзей ---

    public void saveFriends() {
        try (FileWriter writer = new FileWriter(saveFile)) {
            GSON.toJson(friends, writer);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void loadFriends() {
        if (!saveFile.exists()) return;
        try (FileReader reader = new FileReader(saveFile)) {
            Type listType = new TypeToken<ArrayList<String>>() {}.getType();
            List<String> loaded = GSON.fromJson(reader, listType);
            if (loaded != null) {
                friends.clear();
                friends.addAll(loaded);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
