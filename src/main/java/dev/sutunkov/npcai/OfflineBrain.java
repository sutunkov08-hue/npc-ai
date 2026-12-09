package dev.sutunkov.npcai;

import java.util.concurrent.ThreadLocalRandom;

public final class OfflineBrain {

	private static final String[] REPLY = {
			"Не могу связаться с ИИ, но я тут! Что нужно?",
			"Ясно, командир.",
			"Слушаю, продолжай.",
			"Интересная мысль.",
			"Ок, понял тебя.",
			"Хм, надо подумать об этом.",
			"Ага, так и запишем."
	};

	private static final String[] AMBIENT = {
			"Тихо тут...",
			"Слышу что-то поблизости.",
			"Неплохой день для добычи.",
			"Нужно больше дерева.",
			"Кажется, за мной кто-то следит.",
			"Гуляю, осматриваюсь.",
			"Пора что-нибудь накопать."
	};

	private OfflineBrain() {
	}

	public static String reply(String context) {
		String low = context.toLowerCase();
		for (String w : new String[]{"привет", "здравствуй", "hi", "hello"}) {
			if (low.contains(w)) {
				return "Привет! Чем помочь?";
			}
		}
		if (low.contains("как дела")) {
			return "Нормально, живу в Майнкрафте.";
		}
		if (low.contains("кто ты") || low.contains("ты кто")) {
			return "Я Стив, твой NPC-помощник.";
		}
		boolean ambient = low.contains("скажи что-нибудь");
		String[] pool = ambient ? AMBIENT : REPLY;
		return pool[ThreadLocalRandom.current().nextInt(pool.length)];
	}
}
