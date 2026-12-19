    public void sendFriendRequest(String targetName) {
        if (targetName == null || targetName.isBlank()) return;
        String clean = targetName.trim();
        if (isFriend(clean)) return;
        if (incomingRequests.stream().anyMatch(r -> r.equalsIgnoreCase(clean))) {
            acceptFriendRequest(clean);
            return;
        }
        outgoingRequests.add(clean);
        sendWhisperPriority(clean, PREFIX_REQ, "");
        toastManager.push("Заявка отправлена", "Игроку " + clean, clean, config.getAccentColor());
    }

    public void acceptFriendRequest(String requesterName) {
        if (requesterName == null || requesterName.isBlank()) return;
        String clean = requesterName.trim();
        if (!isFriend(clean)) {
            config.friends.add(clean);
            config.save();
        }
        incomingRequests.removeIf(r -> r.equalsIgnoreCase(clean));
        outgoingRequests.removeIf(r -> r.equalsIgnoreCase(clean));
        sendWhisperPriority(clean, PREFIX_ACC, "");
        toastManager.push("Друг добавлен", clean + " в отряде", clean, 0xFF10B981);
    }

    public void declineFriendRequest(String requesterName) {
        incomingRequests.removeIf(r -> r.equalsIgnoreCase(requesterName));
    }

    public void removeFriend(String friendName) {
        config.friends.removeIf(f -> f.equalsIgnoreCase(friendName));
        telemetryMap.keySet().removeIf(k -> k.equalsIgnoreCase(friendName));
        config.save();
    }

    private void sendWhisperPriority(String targetPlayer, String type, String data) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.getNetworkHandler() == null) return;
        String myName = client.player.getName().getString();
        if (targetPlayer.equalsIgnoreCase(myName)) return;
        String packet = data.isEmpty() ? (type + " " + myName) : (type + " " + myName + " " + data);
        client.getNetworkHandler().sendChatCommand("msg " + targetPlayer + " " + packet);
        lastWhisperSentMs = System.currentTimeMillis();
    }

    public void sendSafeWhisper(String targetPlayer, String type, String data) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.getNetworkHandler() == null) return;
        String myName = client.player.getName().getString();
        if (targetPlayer.equalsIgnoreCase(myName)) return;
        if (type.equals(PREFIX_PING) || type.equals(PREFIX_REQ) || type.equals(PREFIX_ACC)) {
            sendWhisperPriority(targetPlayer, type, data);
            return;
        }
        String packet = data.isEmpty() ? (type + " " + myName) : (type + " " + myName + " " + data);
        if (whisperQueue.size() < 10) whisperQueue.offer("msg " + targetPlayer + " " + packet);
    }

    public void broadcastSafeToFriends(String type, String data) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.getNetworkHandler() == null) return;
        Collection<PlayerListEntry> entries = client.getNetworkHandler().getPlayerList();
        for (String friend : config.friends) {
            boolean online = entries.stream().anyMatch(e -> e.getProfile().getName().equalsIgnoreCase(friend));
            if (online) sendSafeWhisper(friend, type, data);
        }
    }

    public void handleIncomingSafePacket(String type, String sender, String payload) {
        if (sender == null || type == null) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (type.equals(PREFIX_REQ)) {
            if (outgoingRequests.stream().anyMatch(r -> r.equalsIgnoreCase(sender))) {
                if (!isFriend(sender)) {
                    config.friends.add(sender);
                    config.save();
                }
                incomingRequests.removeIf(r -> r.equalsIgnoreCase(sender));
                outgoingRequests.removeIf(r -> r.equalsIgnoreCase(sender));
                sendWhisperPriority(sender, PREFIX_ACC, "");
                playNotificationSound(client, true);
                toastManager.push("Новый друг!", sender + " теперь в отряде", sender, 0xFF10B981);
                return;
            }
            if (!isFriend(sender) && incomingRequests.stream().noneMatch(r -> r.equalsIgnoreCase(sender))) {
                incomingRequests.add(sender);
                playNotificationSound(client, true);
                toastManager.push("Заявка в друзья", sender + " (Right Alt)", sender, 0xFFFBBF24);
            }
            return;
        }
        if (type.equals(PREFIX_ACC)) {
            if (!isFriend(sender)) {
                config.friends.add(sender);
                config.save();
            }
            incomingRequests.removeIf(r -> r.equalsIgnoreCase(sender));
            outgoingRequests.removeIf(r -> r.equalsIgnoreCase(sender));
            playNotificationSound(client, true);
            toastManager.push("Заявка принята!", sender + " теперь друг", sender, 0xFF10B981);
            return;
        }
        if (type.equals(PREFIX_HP)) {
            List<String> parts = Arrays.asList(payload.split("_"));
            if (parts.size() >= 5) {
                try {
                    float hp = Float.parseFloat(decodeLettersToNumbers(parts.get(0)));
                    float maxHp = Float.parseFloat(decodeLettersToNumbers(parts.get(1)));
                    double x = Double.parseDouble(decodeLettersToNumbers(parts.get(2)));
                    double y = Double.parseDouble(decodeLettersToNumbers(parts.get(3)));
                    double z = Double.parseDouble(decodeLettersToNumbers(parts.get(4)));
                    telemetryMap.put(sender, new FriendTelemetry(sender, hp, maxHp, x, y, z, System.currentTimeMillis()));
                } catch (NumberFormatException ignored) {}
            }
        }
    }

    public void tick(MinecraftClient client) {
        if (client.player == null) return;
        tickCounter++;
        long now = System.currentTimeMillis();
        if (!whisperQueue.isEmpty() && now - lastWhisperSentMs >= WHISPER_COOLDOWN_MS) {
            String cmd = whisperQueue.poll();
            if (cmd != null && client.getNetworkHandler() != null) {
                client.getNetworkHandler().sendChatCommand(cmd);
                lastWhisperSentMs = now;
            }
        }
        if (tickCounter % 55 == 0 && !config.friends.isEmpty()) {
            String rawNums = String.format(Locale.ROOT, "%.1f_%.1f_%.1f_%.1f_%.1f",
                    client.player.getHealth() + client.player.getAbsorptionAmount(),
                    client.player.getMaxHealth(),
                    client.player.getX(), client.player.getY(), client.player.getZ());
            broadcastSafeToFriends(PREFIX_HP, encodeNumbersToLetters(rawNums));
        }
        telemetryMap.values().removeIf(t -> now - t.lastSeenMs() > 15_000L);
    }

    public void playNotificationSound(MinecraftClient client, boolean friendAlert) {
        if (!config.soundNotifications || client.player == null) return;
        SoundEvent sound = SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value();
        float pitch = 1.55f;
        if (friendAlert) {
            sound = SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP;
            pitch = 1.35f;
        }
        client.player.playSound(sound, 0.75f, pitch);
    }
}
