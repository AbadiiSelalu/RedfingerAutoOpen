package com.xylostr.launcher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** Finds quiet public servers of Steal an Egg through Roblox's public API. */
final class Servers {
    private static final String PLACE = "107778070777162";

    static List<String> quiet() {
        List<String> links = new ArrayList<>();
        try {
            URL url = new URL("https://games.roblox.com/v1/games/" + PLACE
                    + "/servers/Public?limit=100&sortOrder=Asc&excludeFullGames=false");
            HttpURLConnection c = (HttpURLConnection) url.openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            StringBuilder body = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) body.append(line);
            }
            JSONArray data = new JSONObject(body.toString()).getJSONArray("data");
            List<JSONObject> list = new ArrayList<>();
            for (int i = 0; i < data.length(); i++) {
                JSONObject s = data.getJSONObject(i);
                if (s.optInt("playing") < s.optInt("maxPlayers")) list.add(s);
            }
            list.sort((a, b) -> {
                int byPlayers = Integer.compare(a.optInt("playing"), b.optInt("playing"));
                return byPlayers != 0 ? byPlayers : Double.compare(a.optDouble("ping", 9999), b.optDouble("ping", 9999));
            });
            for (JSONObject s : list) {
                links.add("https://www.roblox.com/games/start?placeId=" + PLACE + "&gameInstanceId=" + s.getString("id"));
            }
        } catch (Exception ignored) {
            // an empty list means "join normally"
        }
        return links;
    }
}
