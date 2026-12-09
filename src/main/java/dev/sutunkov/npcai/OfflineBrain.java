package dev.sutunkov.npcai;

import java.util.concurrent.ThreadLocalRandom;

public final class OfflineBrain {

	private static final String[] GREETINGS = {
			"Привет-привет! Как ты?",
			"О, привет! Давно не виделись.",
			"Здравствуй! Чем займёмся?",
			"Хэй! Ты как тут?"
	};
	private static final String[] HOW_ARE_YOU = {
			"Нормально! Только что бродил по округе.",
			"Живой, здоровый, готов к приключениям.",
			"Всё супер. А у тебя как?"
	};
	private static final String[] WHO_AM_I = {
			"Я Надя — твоя напарница в этом мире.",
			"Надя. Хожу, копаю, дерусь. Могу поболтать."
	};
	private static final String[] SKILLS = {
			"Умею следовать за тобой, добывать блоки и бить мобов. Скажи «иди сюда» или «добывай».",
			"Могу копать руду, собирать вещи и сражаться. Дай еду, если меня поранили."
	};
	private static final String[] THANKS = {
			"Всегда пожалуйста!",
			"Обращайся, командир."
	};
	private static final String[] BYE = {
			"Пока! Не пропадай.",
			"До встречи, буду ждать."
	};
	private static final String[] FOOD_TALK = {
			"Еда — это святое. Особенно когда мало здоровья.",
			"Угостить бы меня сейчас чем-нибудь..."
	};
	private static final String[] THINKING = {
			"Хм, интересный вопрос. Дай подумать...",
			"Не уверен, но звучит логично.",
			"Хороший вопрос, честно.",
			"Ну, в этом мире всё возможно.",
			"Сложно сказать. Но я бы рискнул!"
	};
	private static final String[] AGREE = {
			"Согласен!",
			"Точно, поддерживаю.",
			"Вот это я понимаю."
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
	private static final String[] FALLBACK = {
			"Ага, понял тебя.",
			"Интересно, интересно...",
			"Так и запишем!",
			"Продолжай, я слушаю.",
			"Хм, надо это обдумать.",
			"Звучит как план!"
	};

	private OfflineBrain() {
	}

	public static String reply(String context) {
		String low = context.toLowerCase();
		boolean ambient = low.contains("скажи что-нибудь");
		if (ambient) {
			return pick(AMBIENT);
		}
		if (has(low, "привет", "здравствуй", "хай", "hello", "hi ")) {
			return pick(GREETINGS);
		}
		if (has(low, "как дела", "как ты", "как жизнь", "как оно")) {
			return pick(HOW_ARE_YOU);
		}
		if (has(low, "кто ты", "ты кто", "как тебя зовут", "твое имя", "твоё имя")) {
			return pick(WHO_AM_I);
		}
		if (has(low, "что умеешь", "умеешь", "помоги", "помощь", "help", "команды")) {
			return pick(SKILLS);
		}
		if (has(low, "спасибо", "благодарю", "thanks")) {
			return pick(THANKS);
		}
		if (has(low, "пока", "до встречи", "бай", "bye")) {
			return pick(BYE);
		}
		if (has(low, "еда", "есть хочешь", "голоден", "суп", "хлеб", "мясо", "яблок")) {
			return pick(FOOD_TALK);
		}
		if (has(low, "да", "круто", "класс", "молодец", "хорошо")) {
			return pick(AGREE);
		}
		if (low.contains("?")) {
			return pick(THINKING);
		}
		return pick(FALLBACK);
	}

	private static boolean has(String text, String... words) {
		for (String word : words) {
			if (text.contains(word)) {
				return true;
			}
		}
		return false;
	}

	private static String pick(String[] pool) {
		return pool[ThreadLocalRandom.current().nextInt(pool.length)];
	}
}
