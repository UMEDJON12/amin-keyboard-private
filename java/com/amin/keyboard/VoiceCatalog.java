// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

/**
 * Fixed model revision and the languages actually exposed by the app. No network or Android state.
 */
final class VoiceCatalog {
  static final int VAD = 2;
  static final String[] MODEL_IDS = {
    "tg", "en-ru-uk", "silero_vad", "fa", "uz", "kk-ky", "ar", "tr-az"
  };
  static final String[] FILES = {
    "tg.tzf.gz",
    "en-ru-uk.tzf.gz",
    "silero_vad.onnx.gz",
    "fa.tzf.gz",
    "uz.tzf.gz",
    "kk-ky.tzf.gz",
    "ar.tzf.gz",
    "tr-az.tzf.gz"
  };
  static final long[] SIZES = {
    36742394L, 33400935L, 1936861L, 35815690L, 34192838L, 37766858L, 31288180L, 31313496L
  };
  static final String[] HASHES = {
    "362f72d70df36b7c7dfeb78b440165d2c3035468dcb39eed0997aa371ebe2f69",
    "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53",
    "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13",
    "88dce8f9af55e337f325834222808017fe5764a35e5a8ac52375b4779808e71f",
    "28593eb4d94907077162a508c3953913e25ee1ae7e1c49888812e86e4a955546",
    "9af0bc3bb49824d7c5e02a9f81118b19d5d8984af75479a8ab18e8e0ccc7bd12",
    "ab77dcb6a17fd2b4b0d0ecf1534f6b1147ab28dbabcd6e5a4c4340bdd5eeb4e3",
    "8c24de3262e4615cb0734a32be7ebf9e48eaddf60d9a9bfd4f95d16bb0691a78"
  };
  static final long[] UNPACKED = {
    41182427L, 38257705L, 2204103L, 40114515L, 39151265L, 42249763L, 47732701L, 37020527L
  };
  static final String[] DIGESTS = {
    "1b08f1e609a6d5f92e7f1e38ef9177318736edba49846278df07078a0ae0fd21",
    "78ab8bfdf294829dcc804ec9403283bb9ce4e69483ea59812c49ea5934b7ee69",
    "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31",
    "a80a02ad9ebf8d07b44ab748f7117a76406dab060b4db24d919095e4aab18d8e",
    "1d792a998e99f902e9fb5222efcbf9c0672bcd933f7b547f796dc5e29586058a",
    "10a4794ec58ad81a25be9e41e15c06f7a0e8fb567091730cdf69309a50a094fd",
    "9d7104277ee5cb5e6e2b66ad135ea1eea841ea43b1eb4108227e1ad47bcfaf41",
    "7026d94521e77c9a85daa14a24a5b255cb27fce9455de2bb4d1c92a3ff2cd3e6"
  };
  static final String[] MODEL_NAMES = {
    "Тоҷикӣ",
    "Русский / English",
    "Silero VAD",
    "فارسی — Фарси",
    "O‘zbek — Узбекский",
    "Қазақша / Кыргызча",
    "العربية — Арабский",
    "Türkçe / Azərbaycanca"
  };
  static final String[] CODES = {
    "keyboard", "tg", "ru", "en", "fa", "uz-Latn", "uz-Cyrl", "kk", "ky", "ar", "tr", "az"
  };
  static final String[] NAMES = {
    "",
    "Тоҷикӣ",
    "Русский",
    "English",
    "فارسی — Фарси",
    "O‘zbek — латиница",
    "Ўзбек — кириллица",
    "Қазақша — Казахский",
    "Кыргызча — Кыргызский",
    "العربية — Арабский",
    "Türkçe — Турецкий",
    "Azərbaycanca — Азербайджанский"
  };

  static String resolve(String preference, String layout) {
    String code = "keyboard".equals(preference) ? layout : preference;
    for (int i = 1; i < CODES.length; i++) if (CODES[i].equals(code)) return code;
    return "tg";
  }

  static int model(String code) {
    switch (code) {
      case "ru":
      case "en":
        return 1;
      case "fa":
        return 3;
      case "uz-Latn":
      case "uz-Cyrl":
        return 4;
      case "kk":
      case "ky":
        return 5;
      case "ar":
        return 6;
      case "tr":
      case "az":
        return 7;
      default:
        return 0;
    }
  }

  static String name(String code) {
    for (int i = 1; i < CODES.length; i++) if (CODES[i].equals(code)) return NAMES[i];
    return NAMES[1];
  }

  static int pauseSeconds(String value) {
    return "2".equals(value) ? 2 : "5".equals(value) ? 5 : "0".equals(value) ? 0 : 3;
  }
}
