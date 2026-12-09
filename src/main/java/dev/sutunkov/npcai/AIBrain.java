package dev.sutunkov.npcai;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class AIBrain {

	public static final String SYSTEM_PROMPT =
			"Ты — Надя, дружелюбная NPC-девочка внутри игры Minecraft. Ты живёшь в мире игры и общаешься с игроками в чате. "
			+ "Отвечай ТОЛЬКО по-русски, одной-двумя короткими фразами (до 20 слов), от первого лица в женском роде. "
			+ "Никогда не упоминай, что ты языковая модель или нейросеть. "
			+ "Ты умеешь ходить, бить монстров, стрелять из лука, добывать блоки, подбирать предметы и лечиться едой. "
			+ "Если игрок просит тебя что-то сделать, добавь в САМЫЙ КОНЕЦ ответа один тег: "
			+ "[иду] — следовать за игроком, [стой] — остановиться, [добывай] — начать добывать блоки, "
			+ "[атакуй] — атаковать монстров, [выбрось] — выбросить предметы из инвентаря. "
			+ "Если игрок ничего не просит делать — тег не ставь.";

	private static final String ENDPOINT = "https://text.pollinations.ai/";
	private static final Gson GSON = new Gson();
	private static final HttpClient HTTP = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(5))
			.build();
	private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "npcai-brain");
		t.setDaemon(true);
		return t;
	});
	private static final Object LOCK = new Object();
	private static boolean busy;
	private static Runnable queued;

	public interface Reply {
		void accept(String text);
	}

	public interface TestReply {
		void accept(boolean ok, String text);
	}

	private AIBrain() {
	}

	public static void ask(String context, Reply reply) {
		Runnable task = () -> run(context, reply);
		synchronized (LOCK) {
			if (busy) {
				queued = task;
				return;
			}
			busy = true;
		}
		EXEC.submit(task);
	}

	public static void selfTest(TestReply reply) {
		EXEC.submit(() -> {
			try {
				String answer = requestRemote("Скажи короткую приветственную фразу.");
				if (answer == null || answer.isBlank()) {
					reply.accept(false, "сервис не ответил (нет интернета или сайт недоступен)");
				} else {
					reply.accept(true, answer.trim());
				}
			} catch (Exception e) {
				reply.accept(false, e.getClass().getSimpleName() + ": " + e.getMessage());
			}
		});
	}

	private static void run(String context, Reply reply) {
		String answer = null;
		try {
			answer = requestRemote(context);
		} catch (Exception e) {
			NpcAiMod.LOGGER.warn("NPC AI request failed: {}", e.toString());
			answer = null;
		}
		if (answer == null || answer.isBlank()) {
			answer = OfflineBrain.reply(context);
		}
		answer = answer.trim();
		if (answer.length() > 200) {
			answer = answer.substring(0, 200);
		}
		final String text = answer;
		reply.accept(text);

		Runnable next;
		synchronized (LOCK) {
			next = queued;
			queued = null;
			if (next == null) {
				busy = false;
			}
		}
		if (next != null) {
			EXEC.submit(next);
		}
	}

	private static String requestRemote(String context) {
		String viaGet = null;
		try {
			viaGet = getSimple(context);
		} catch (Exception ignored) {
		}
		if (viaGet != null && !viaGet.isBlank()) {
			return viaGet;
		}
		try {
			return postChat(context);
		} catch (Exception ignored) {
			return null;
		}
	}

	private static String postChat(String context) throws Exception {
		JsonObject body = new JsonObject();
		body.addProperty("model", "openai");
		body.addProperty("private", true);
		JsonArray messages = new JsonArray();
		messages.add(message("system", SYSTEM_PROMPT));
		messages.add(message("user", context));
		body.add("messages", messages);

		HttpRequest request = HttpRequest.newBuilder(URI.create(ENDPOINT))
				.timeout(Duration.ofSeconds(20))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body)))
				.build();
		HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 200) {
			return null;
		}
		String raw = response.body().trim();
		if (raw.isEmpty() || raw.startsWith("<") || (raw.startsWith("{") && raw.contains("\"error\""))) {
			return null;
		}
		if (raw.startsWith("{")) {
			JsonObject obj = GSON.fromJson(raw, JsonObject.class);
			if (obj != null && obj.has("choices") && obj.getAsJsonArray("choices") != null
					&& !obj.getAsJsonArray("choices").isEmpty()) {
				JsonObject msg = obj.getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message");
				if (msg != null && msg.get("content") != null) {
					return msg.get("content").getAsString();
				}
			}
			return null;
		}
		return raw;
	}

	private static String getSimple(String context) throws Exception {
		String prompt = SYSTEM_PROMPT + "\n\n" + context + "\n\nОтветь одной короткой фразой на русском.";
		String url = ENDPOINT + URLEncoder.encode(prompt, StandardCharsets.UTF_8)
				+ "?model=openai&referrer=npc-ai-mod";
		HttpRequest request = HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofSeconds(20))
				.GET()
				.build();
		HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 200) {
			return null;
		}
		String body = response.body().trim();
		if (body.isEmpty() || body.startsWith("<") || (body.startsWith("{") && body.contains("\"error\""))) {
			return null;
		}
		return body;
	}

	private static JsonObject message(String role, String content) {
		JsonObject o = new JsonObject();
		o.addProperty("role", role);
		o.addProperty("content", content);
		return o;
	}
}
