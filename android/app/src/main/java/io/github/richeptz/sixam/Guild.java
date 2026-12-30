package io.github.richeptz.sixam;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** ข้อมูลเซิร์ฟเวอร์ที่แปลงจาก widget.json ของ Discord */
final class Guild {
    // "LunaBot", "Music BOT" = บอท แต่ "Abbott", "Bottle" ไม่ใช่ (กฎเดียวกับ index.html)
    private static final Pattern BOT = Pattern.compile("(Bot|BOT|bot)(?![a-z])");

    static final class Member {
        String name, status, avatarUrl, game, channelId;

        String statusLabel() {
            return switch (status) {
                case "online" -> "ออนไลน์";
                case "dnd" -> "ห้ามรบกวน";
                case "idle" -> "ไม่อยู่";
                default -> status;
            };
        }

        /** บรรทัดใต้ชื่อ: เกมที่เล่น หรือสถานะถ้าไม่ได้เล่นเกม */
        String activity() {
            return game.isEmpty() ? statusLabel() : "กำลังเล่น " + game;
        }

        private int order() {
            return switch (status) {
                case "online" -> 0;
                case "dnd" -> 1;
                case "idle" -> 2;
                default -> 3;
            };
        }
    }

    static final class Room {
        final String id, name;
        final List<Member> people = new ArrayList<>();

        Room(String id, String name) {
            this.id = id;
            this.name = name;
        }

        String countLabel() {
            return people.isEmpty() ? "ว่าง" : people.size() + " คน";
        }
    }

    String name;
    int online;
    final List<Room> rooms = new ArrayList<>();
    final List<Member> people = new ArrayList<>();
    final List<Member> bots = new ArrayList<>();

    /** ทุกคน โดยบอทอยู่ท้ายสุด */
    List<Member> everyone() {
        List<Member> all = new ArrayList<>(people);
        all.addAll(bots);
        return all;
    }

    String onlineLabel() {
        return "ออนไลน์ — " + people.size() + " คน";
    }

    static Guild parse(String json) throws JSONException {
        JSONObject data = new JSONObject(json);
        Guild g = new Guild();
        JSONArray members = data.getJSONArray("members");
        g.name = data.optString("name", "6AM");
        g.online = data.optInt("presence_count", members.length());

        for (int i = 0; i < members.length(); i++) {
            JSONObject o = members.getJSONObject(i);
            Member m = new Member();
            m.name = o.optString("username", "?");
            m.status = o.optString("status");
            m.avatarUrl = o.optString("avatar_url");
            m.channelId = o.isNull("channel_id") ? null : o.optString("channel_id");
            JSONObject game = o.optJSONObject("game");
            m.game = game == null ? "" : game.optString("name");
            (BOT.matcher(m.name).find() ? g.bots : g.people).add(m);
        }
        Comparator<Member> order = Comparator.comparingInt(Member::order)
                .thenComparing(m -> m.name, String.CASE_INSENSITIVE_ORDER);
        g.people.sort(order);
        g.bots.sort(order);

        JSONArray channels = data.optJSONArray("channels");
        List<JSONObject> sorted = new ArrayList<>();
        for (int i = 0; channels != null && i < channels.length(); i++) sorted.add(channels.getJSONObject(i));
        sorted.sort(Comparator.comparingInt(c -> c.optInt("position")));
        Map<String, Room> rooms = new LinkedHashMap<>();
        for (JSONObject c : sorted) rooms.put(c.optString("id"), new Room(c.optString("id"), c.optString("name")));
        for (Member m : g.people) {
            // ห้องที่คนทั่วไปมองไม่เห็นจะไม่มีชื่ออยู่ใน channels
            if (m.channelId != null) rooms.computeIfAbsent(m.channelId, id -> new Room(id, "ห้องส่วนตัว")).people.add(m);
        }
        g.rooms.addAll(rooms.values());
        return g;
    }
}
