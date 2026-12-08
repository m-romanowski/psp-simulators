package dev.marcinromanowski.pspsim;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.json.JsonMapper;

public final class TheNulReplaysOfARequest {

  public static final char NUL = '\u0000';

  static final int THE_SHORTEST_VALUE_A_NUL_REPLACES_A_CHARACTER_INSIDE = 3;

  static final String ENCODED_IN_A_URL = "%00";

  static final String ESCAPED_IN_JSON = "\\u0000";

  static final String A_FORM = "application/x-www-form-urlencoded";

  static final String A_BODY_NO_NUL_CAN_BE_PLACED_IN =
      "a recorded provider request carries a body of a media type this sweep cannot place a NUL"
          + " in, so every value of it would go untested while the sweep reports it swept the"
          + " request: ";

  private final JsonMapper json;

  public TheNulReplaysOfARequest(JsonMapper json) {
    this.json = json;
  }

  public List<ANulReplay> of(ARecordedWireRequest recorded) {
    List<ANulReplay> replays = new ArrayList<>();
    String query = recorded.query();
    if (query != null) {
      for (int at = 0; at < thePairsOf(query).size(); at++) {
        replays.add(withANulInTheQuery(recorded, query, at));
      }
    }
    String body = recorded.body();
    if (body != null && !body.isEmpty()) {
      replays.addAll(theBodyReplaysOf(recorded, body));
    }
    for (ANulReplay replay : replays) {
      if (theNulsIn(replay.path(), replay.body())
          != theNulsIn(recorded.path(), recorded.body()) + 1) {
        throw new IllegalStateException(
            "the replay of "
                + replay.where()
                + " of "
                + recorded.said()
                + " does not carry exactly one NUL more than the request it replays");
      }
    }
    return List.copyOf(replays);
  }

  public static String withANulInside(String value) {
    int characters = value.codePointCount(0, value.length());
    int middle = value.offsetByCodePoints(0, characters / 2);
    if (characters >= THE_SHORTEST_VALUE_A_NUL_REPLACES_A_CHARACTER_INSIDE) {
      return value.substring(0, middle)
          + NUL
          + value.substring(value.offsetByCodePoints(middle, 1));
    }
    String before = value.substring(0, middle);
    String after = value.substring(middle);
    return (before.isEmpty() ? "x" : before) + NUL + (after.isEmpty() ? "x" : after);
  }

  public static boolean isAForm(ARecordedWireRequest recorded) {
    return theMediaTypeOf(recorded).equals(A_FORM);
  }

  public static boolean isJson(ARecordedWireRequest recorded) {
    String media = theMediaTypeOf(recorded);
    return media.equals("application/json") || media.endsWith("+json");
  }

  private List<ANulReplay> theBodyReplaysOf(ARecordedWireRequest recorded, String body) {
    List<ANulReplay> replays = new ArrayList<>();
    if (isAForm(recorded)) {
      for (int at = 0; at < thePairsOf(body).size(); at++) {
        replays.add(withANulInTheForm(recorded, body, at));
      }
      return List.copyOf(replays);
    }
    if (isJson(recorded)) {
      for (AJsonString string : theStringsOf(body)) {
        replays.add(withANulInTheJson(recorded, body, string));
      }
      return List.copyOf(replays);
    }
    throw new IllegalStateException(
        A_BODY_NO_NUL_CAN_BE_PLACED_IN
            + recorded.header("Content-Type")
            + " on "
            + recorded.said());
  }

  private static String theMediaTypeOf(ARecordedWireRequest recorded) {
    String type = recorded.header("Content-Type");
    return type == null ? "" : type.toLowerCase(Locale.ROOT).split(";", 2)[0].strip();
  }

  private static int theNulsIn(String path, @Nullable String body) {
    int nuls = theOccurrencesOf(ENCODED_IN_A_URL, path);
    if (body != null) {
      nuls += theOccurrencesOf(ENCODED_IN_A_URL, body) + theOccurrencesOf(ESCAPED_IN_JSON, body);
    }
    return nuls;
  }

  private static int theOccurrencesOf(String encoded, String in) {
    int occurrences = 0;
    for (int at = in.indexOf(encoded); at >= 0; at = in.indexOf(encoded, at + encoded.length())) {
      occurrences++;
    }
    return occurrences;
  }

  private static ANulReplay withANulInTheQuery(
      ARecordedWireRequest recorded, String query, int at) {
    return new ANulReplay(
        "query parameter " + theNameOf(thePairsOf(query).get(at)),
        recorded.method(),
        recorded.route() + "?" + withANulInPair(query, at),
        recorded.headers(),
        recorded.body());
  }

  private static ANulReplay withANulInTheForm(ARecordedWireRequest recorded, String body, int at) {
    return new ANulReplay(
        "form field " + theNameOf(thePairsOf(body).get(at)),
        recorded.method(),
        recorded.path(),
        recorded.headers(),
        withANulInPair(body, at));
  }

  private ANulReplay withANulInTheJson(
      ARecordedWireRequest recorded, String body, AJsonString placed) {
    return new ANulReplay(
        "JSON string at " + placed.pointer(),
        recorded.method(),
        recorded.path(),
        recorded.headers(),
        body.substring(0, placed.from())
            + json.writeValueAsString(withANulInside(placed.value()))
            + body.substring(placed.to()));
  }

  private static List<String> thePairsOf(String pairs) {
    List<String> carried = new ArrayList<>();
    for (String pair : pairs.split("&", -1)) {
      if (!pair.isEmpty()) {
        carried.add(pair);
      }
    }
    return List.copyOf(carried);
  }

  private static String withANulInPair(String pairs, int at) {
    List<String> placed = new ArrayList<>();
    int carried = 0;
    for (String pair : pairs.split("&", -1)) {
      if (pair.isEmpty() || carried++ != at) {
        placed.add(pair);
        continue;
      }
      placed.add(
          theRawNameOf(pair)
              + "="
              + URLEncoder.encode(withANulInside(theValueOf(pair)), StandardCharsets.UTF_8));
    }
    return String.join("&", placed);
  }

  private static String theRawNameOf(String pair) {
    int equals = pair.indexOf('=');
    return equals < 0 ? pair : pair.substring(0, equals);
  }

  private static String theNameOf(String pair) {
    return URLDecoder.decode(theRawNameOf(pair), StandardCharsets.UTF_8);
  }

  private static String theValueOf(String pair) {
    int equals = pair.indexOf('=');
    return equals < 0 ? "" : URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8);
  }

  private record AJsonString(String pointer, String value, int from, int to) {}

  private List<AJsonString> theStringsOf(String body) {
    List<AJsonString> strings = new ArrayList<>();
    try (JsonParser parser = json.createParser(body)) {
      for (JsonToken token = parser.nextToken(); token != null; token = parser.nextToken()) {
        if (token != JsonToken.VALUE_STRING) {
          continue;
        }
        int from = Math.toIntExact(parser.currentTokenLocation().getCharOffset());
        String value = parser.getString();
        String pointer = parser.streamReadContext().pathAsPointer().toString();
        int to = Math.toIntExact(parser.currentLocation().getCharOffset());
        String literal = body.substring(from, to);
        if (!value.equals(json.readValue(literal, String.class))) {
          throw new IllegalStateException(
              "the JSON string at "
                  + pointer
                  + " was located at characters "
                  + from
                  + " to "
                  + to
                  + ", which hold "
                  + literal
                  + " rather than the value the parser read");
        }
        strings.add(new AJsonString(pointer, value, from, to));
      }
    }
    return List.copyOf(strings);
  }
}
