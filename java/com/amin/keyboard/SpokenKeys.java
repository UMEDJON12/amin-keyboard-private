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
