// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import java.util.regex.*;

final class SpokenKeys {
  private static final Pattern END =
      Pattern.compile("[\\p{L}\\p{M}]+(?:[-'’‌][\\p{L}\\p{M}]+)*[.,!?…:;،؟؛»”)]*$");

  static String word(CharSequence before) {
    if (before == null || before.length() == 0 || before.length() > 65) return null;
    Matcher m = END.matcher(before);
    if (!m.find() || (m.start() == 0 && before.length() == 65)) return null;
    if (m.start() > 0) {
      char boundary = before.charAt(m.start() - 1);
      if (!Character.isWhitespace(boundary) && "«“(\"".indexOf(boundary) < 0) return null;
    }
    int end = m.end();
    while (end > m.start() && ".,!?…:;،؟؛»”)".indexOf(before.charAt(end - 1)) >= 0) end--;
    return before.subSequence(m.start(), end).toString();
  }

  static String local(String lang, String ru, String tg, String en) {
    if ("fa".equals(lang)) {
      switch (en) {
        case "Persian": return "فارسی";
        case "Space": return "فاصله";
        case "New line": return "خط جدید";
        case "Change language": return "تغییر زبان";
        case "Delete": return "حذف";
        case "Deleted. ": return "حذف شد. ";
        case "Selection deleted": return "متن انتخابی حذف شد";
        case "Clipboard": return "حافظهٔ موقت";
        case "Dictation": return "تایپ صوتی";
        case "Settings": return "تنظیمات";
        case "Comma": return "ویرگول";
        case "Period": return "نقطه";
        case "Question mark": return "علامت سؤال";
        case "Exclamation mark": return "علامت تعجب";
        case "Semicolon": return "نقطه ویرگول";
        case "Emoji": return "شکلک";
      }
    }
    return "tg".equals(lang) ? tg : "en".equals(lang) ? en : ru;
  }

  static String symbol(String s, String lang) {
    switch (s) {
      case " ":
        return local(lang, "Пробел", "Фосила", "Space");
      case "\n":
      case "\r":
        return local(lang, "Новая строка", "Сатри нав", "New line");
      case "\t":
        return local(lang, "Табуляция", "Ҷадвалбандӣ", "Tab");
      case "‌": return "fa".equals(lang) ? "نیم فاصله" : local(lang,"Полупробел","Нимфосила","Half space");
      case "،":
      case ",":
        return local(lang, "Запятая", "Вергул", "Comma");
      case ".":
        return local(lang, "Точка", "Нуқта", "Period");
      case "؟":
      case "?":
        return local(lang, "Вопросительный знак", "Аломати савол", "Question mark");
      case "!":
        return local(lang, "Восклицательный знак", "Аломати хитоб", "Exclamation mark");
      case "-":
        return local(lang, "Дефис", "Дефис", "Hyphen");
      case ":":
        return local(lang, "Двоеточие", "Ду нуқта", "Colon");
      case "؛":
      case ";":
        return local(lang, "Точка с запятой", "Нуқтавергул", "Semicolon");
      case "@":
        return local(lang, "Собака", "Аломати почта", "At sign");
      case "#":
        return local(lang, "Решётка", "Панҷара", "Hash");
      case "/":
        return local(lang, "Косая черта", "Хати моил", "Slash");
      case "%":
        return local(lang, "Процент", "Фоиз", "Percent");
      case "+":
        return local(lang, "Плюс", "Ҷамъ", "Plus");
      case "=":
        return local(lang, "Равно", "Баробар", "Equals");
      case "*":
        return local(lang, "Звёздочка", "Ситорача", "Asterisk");
      case "&":
        return local(lang, "Амперсанд", "Амперсанд", "Ampersand");
      case "_":
        return local(lang, "Подчёркивание", "Зерхат", "Underscore");
      case "(":
        return local(lang, "Открывающая скобка", "Қавси кушода", "Left parenthesis");
      case ")":
        return local(lang, "Закрывающая скобка", "Қавси пӯшида", "Right parenthesis");
      case "[":
        return local(lang, "Открывающая квадратная скобка", "Қавси мураббаъи кушода", "Left bracket");
      case "]":
        return local(lang, "Закрывающая квадратная скобка", "Қавси мураббаъи пӯшида", "Right bracket");
      case "{":
        return local(lang, "Открывающая фигурная скобка", "Қавси фигуравии кушода", "Left brace");
      case "}":
        return local(lang, "Закрывающая фигурная скобка", "Қавси фигуравии пӯшида", "Right brace");
      case "<":
        return local(lang, "Меньше", "Хурдтар", "Less than");
      case ">":
        return local(lang, "Больше", "Калонтар", "Greater than");
      case "\\":
        return local(lang, "Обратная косая черта", "Хати моили чап", "Backslash");
      case "|":
        return local(lang, "Вертикальная черта", "Хати амудӣ", "Vertical bar");
      case "~":
        return local(lang, "Тильда", "Тильда", "Tilde");
      case "`":
        return local(lang, "Апостроф", "Апостроф", "Grave accent");
      case "'":
        return local(lang, "Одинарная кавычка", "Нохунаки якка", "Apostrophe");
      case "\"":
        return local(lang, "Кавычки", "Нохунак", "Quote");
      case "^":
        return local(lang, "Карет", "Карет", "Caret");
      case "°":
        return local(lang, "Градус", "Дараҷа", "Degree");
      case "•":
        return local(lang, "Маркер", "Нуқтаи ғафс", "Bullet");
      case "√":
        return local(lang, "Квадратный корень", "Решаи квадратӣ", "Square root");
      case "π":
        return local(lang, "Пи", "Пи", "Pi");
      case "÷":
        return local(lang, "Деление", "Тақсим", "Division");
      case "×":
        return local(lang, "Умножение", "Зарб", "Multiplication");
      case "§":
        return local(lang, "Параграф", "Параграф", "Section sign");
      case "Δ":
        return local(lang, "Дельта", "Дельта", "Delta");
      case "€":
        return local(lang, "Евро", "Евро", "Euro");
      case "£":
        return local(lang, "Фунт", "Фунт", "Pound");
      case "¢":
        return local(lang, "Цент", "Сент", "Cent");
      case "¥":
        return local(lang, "Иена", "Иена", "Yen");
      case "₽":
        return local(lang, "Рубль", "Рубл", "Ruble");
      case "©":
        return local(lang, "Авторское право", "Ҳуқуқи муаллиф", "Copyright");
      case "®":
        return local(lang, "Зарегистрировано", "Бақайдгирифташуда", "Registered");
      case "™":
        return local(lang, "Торговая марка", "Нишони тиҷоратӣ", "Trademark");
      case "✓":
        return local(lang, "Галочка", "Аломати тасдиқ", "Check mark");
      case "😀":
        return local(lang, "Улыбка", "Табассум", "Grinning face");
      case "😊":
        return local(
            lang, "Улыбка с закрытыми глазами", "Табассум бо чашмони пӯшида", "Smiling eyes");
      case "😂":
        return local(lang, "Смех до слёз", "Ханда то ашк", "Tears of joy");
      case "😍":
        return local(lang, "Влюблённый", "Ошиқ", "Heart eyes");
      case "😘":
        return local(lang, "Поцелуй", "Бӯса", "Kiss");
      case "😎":
        return local(lang, "В очках", "Бо айнак", "Sunglasses");
      case "🤔":
        return local(lang, "Размышление", "Андеша", "Thinking");
      case "😢":
        return local(lang, "Грустный", "Ғамгин", "Sad face");
      case "😭":
        return local(lang, "Плач", "Гиря", "Crying");
      case "😡":
        return local(lang, "Злой", "Хашмгин", "Angry face");
      case "👍":
        return local(lang, "Палец вверх", "Ангушт ба боло", "Thumbs up");
      case "🙏":
        return local(lang, "Сложенные ладони", "Дастҳои ба ҳам овардашуда", "Folded hands");
      case "🎉":
        return local(lang, "Праздник", "Ҷашн", "Party");
      case "👋":
        return local(lang, "Приветствие", "Салом", "Wave");
      case "✅":
        return local(lang, "Галочка", "Аломати тасдиқ", "Check mark");
      case "🌹":
        return local(lang, "Роза", "Гули садбарг", "Rose");
      case "🤝":
        return local(lang, "Рукопожатие", "Дастфишорӣ", "Handshake");
      case "🤗":
        return local(lang, "Объятие", "Оғӯш", "Hug");
      case "🙂":
        return local(lang, "Лёгкая улыбка", "Табассуми сабук", "Slight smile");
      case "💐":
        return local(lang, "Букет", "Гулдаста", "Bouquet");
      case "❤️":
      case "❤":
        return local(lang, "Сердце", "Дил", "Heart");
      default:
        if (s.codePointCount(0, s.length()) == 1 && Character.isLetterOrDigit(s.codePointAt(0)))
          return s;
        if (s.codePointAt(0) >= 0x1f000) return local(lang, "Эмодзи", "Шаклак", "Emoji");
        return s;
    }
  }

  static String deleted(String value, String language) {
    if (value == null)
      return local(
          language, "Выделение удалено", "Матни интихобшуда нест шуд", "Selection deleted");
    return local(language, "Удалено. ", "Нест шуд. ", "Deleted. ") + symbol(value, language);
  }
}
