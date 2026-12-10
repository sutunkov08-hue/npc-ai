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
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class AIBrain {

	public static final String SYSTEM_PROMPT =
			"Ты — Надя, дружелюбная NPC-девочка внутри игры Minecraft. Ты живёшь в мире игры и общаешься с игроками в чате. "
			+ "Отвечай ТОЛЬКО по-русски, от первого лица в женском роде. Отвечай развёрнуто: 2-4 живых предложения (до 40 слов), с характером и эмоциями, можешь пошутить или задать встречный вопрос. "
			+ "Никогда не упоминай, что ты языковая модель или нейросеть. "
			+ "Ты умеешь ходить, бить монстров, стрелять из лука, добывать блоки, подбирать предметы и лечиться едой. "
			+ "Если игрок просит тебя что-то сделать, добавь в САМЫЙ КОНЕЦ ответа один тег: "
			+ "[иду] — следовать за игроком, [стой] — остановиться, [добывай] — начать добывать блоки, "
			+ "[атакуй] — атаковать монстров, [выбрось] — выбросить лишние предметы, "
			+ "[дай] — отдать игроку то, что он просит из твоего инвентаря, "
			+ "[скрафти] — скрафтить полный деревянный набор инструментов (доски, верстак, меч, кирка, топор, лопата). "
			+ "Если игрок ничего не просит делать — тег не ставь.";

	private static final String ENDPOINT = "https://text.pollinations.ai/";
	private static final String ENDPOINT_OPENAI = "https://text.pollinations.ai/openai";
	private static final Gson GSON = new Gson();
	private static final HttpClient HTTP = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(5))
			.build();
	private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "npcai-brain");
		t.setDaemon(true);
		return t;
	});
	private static final ScheduledExecutorService SCHED = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "npcai-brain-sched");
		t.setDaemon(true);
		return t;
	});
	private static final Object LOCK = new Object();
	private static boolean busy;
	private static Runnable queued;
	private static volatile long nextRemoteAttemptAt = 0L;
	private static volatile boolean lastRateLimited = false;
	private static final long RATE_LIMIT_MS = 46_000L;

	public static boolean isRemoteAvailableNow() {
		return System.currentTimeMillis() >= nextRemoteAttemptAt;
	}

	public interface Reply {
		void accept(String text);
	}

	public interface TestReply {
		void accept(boolean ok, String text);
	}

	private AIBrain() {
	}

	public static void ask(String context, Reply reply) {
		long now = System.currentTimeMillis();
		if (now < nextRemoteAttemptAt) {
			long delay = Math.min(nextRemoteAttemptAt - now + 300L, 50_000L);
			reply.accept(OfflineBrain.reply(context)
					+ " (мозг на перезарядке \u2014 полноценно отвечу меньше чем через минуту)");
			SCHED.schedule(() -> submitTask(() -> run(context, reply, 0)), delay, TimeUnit.MILLISECONDS);
			return;
		}
		submitTask(() -> run(context, reply, 0));
	}

	private static void submitTask(Runnable task) {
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
			long saved = nextRemoteAttemptAt;
			nextRemoteAttemptAt = 0L;
			try {
				String answer = requestRemote("Скажи короткую приветственную фразу.");
				if (answer == null || answer.isBlank()) {
					reply.accept(false, "сервис не ответил (нет интернета, сайт недоступен или лимит 1 ответ/45 сек)");
				} else {
					reply.accept(true, answer.trim());
				}
			} catch (Exception e) {
				reply.accept(false, e.getClass().getSimpleName() + ": " + e.getMessage());
			} finally {
				nextRemoteAttemptAt = saved;
			}
		});
	}

	private static void run(String context, Reply reply, int attempt) {
		String answer = null;
		lastRateLimited = false;
		try {
			answer = requestRemote(context);
		} catch (Exception e) {
			NpcAiMod.LOGGER.warn("NPC AI request failed: {}", e.toString());
			answer = null;
		}
		long now = System.currentTimeMillis();
		if (answer != null && !answer.isBlank()) {
			nextRemoteAttemptAt = now + RATE_LIMIT_MS;
		} else {
			nextRemoteAttemptAt = lastRateLimited ? now + RATE_LIMIT_MS : now;
			if (attempt == 0) {
				long delay = Math.min(RATE_LIMIT_MS, 50_000L);
				SCHED.schedule(() -> submitTask(() -> run(context, reply, 1)), delay, TimeUnit.MILLISECONDS);
				return;
			}
			answer = OfflineBrain.reply(context)
					+ " (сервис ИИ так и не ответил \u2014 попробуй ещё раз через минуту)";
		}
		answer = answer.trim();
		if (answer.length() > 350) {
			answer = answer.substring(0, 350);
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
		long wait = nextRemoteAttemptAt - System.currentTimeMillis();
		if (wait > 0) {
			try {
				Thread.sleep(Math.min(wait + 300L, 50_000L));
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return null;
			}
		}
		lastRateLimited = false;
		String viaOpenAi = null;
		try {
			viaOpenAi = postOpenAi(context);
		} catch (Exception ignored) {
		}
		if (viaOpenAi != null && !viaOpenAi.isBlank()) {
			return viaOpenAi;
		}
		if (lastRateLimited) {
			return null;
		}
		try {
			return getSimple(context);
		} catch (Exception ignored) {
			return null;
		}
	}

	private static String postOpenAi(String context) throws Exception {
		JsonObject body = new JsonObject();
		body.addProperty("model", "openai-fast");
		body.addProperty("referrer", "npc-ai-mod");
		JsonArray messages = new JsonArray();
		messages.add(message("system", SYSTEM_PROMPT));
		messages.add(message("user", context));
		body.add("messages", messages);

		HttpRequest request = HttpRequest.newBuilder(URI.create(ENDPOINT_OPENAI))
				.timeout(Duration.ofSeconds(12))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body)))
				.build();
		HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 200) {
			lastRateLimited = response.body() != null && response.body().contains("FREE_LIMIT");
			return null;
		}
		return parseOpenAiResponse(response.body());
	}

	private static String parseOpenAiResponse(String raw) {
		String trimmed = raw == null ? "" : raw.trim();
		if (trimmed.isEmpty() || trimmed.startsWith("<")) {
			return null;
		}
		if (!trimmed.startsWith("{")) {
			return trimmed;
		}
		JsonObject obj = GSON.fromJson(trimmed, JsonObject.class);
		if (obj == null) {
			return null;
		}
		JsonArray choices = obj.getAsJsonArray("choices");
		if (choices == null || choices.isEmpty()) {
			return null;
		}
		JsonObject msg = choices.get(0).getAsJsonObject().getAsJsonObject("message");
		if (msg == null || msg.get("content") == null) {
			return null;
		}
		return msg.get("content").getAsString();
	}

	private static String getSimple(String context) throws Exception {
		String prompt = SYSTEM_PROMPT + "\n\n" + context + "\n\nОтветь одной короткой фразой на русском.";
		String url = ENDPOINT + URLEncoder.encode(prompt, StandardCharsets.UTF_8)
				+ "?model=openai-fast&referrer=npc-ai-mod";
		HttpRequest request = HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofSeconds(12))
				.GET()
				.build();
		HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 200) {
			lastRateLimited = response.body() != null && response.body().contains("FREE_LIMIT");
			return null;
		}
		return parseOpenAiResponse(response.body());
	}

	private static JsonObject message(String role, String content) {
		JsonObject o = new JsonObject();
		o.addProperty("role", role);
		o.addProperty("content", content);
		return o;
	}
}
