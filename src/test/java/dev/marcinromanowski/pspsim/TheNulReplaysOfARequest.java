package dev.marcinromanowski.pspsim;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SequencedMap;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.json.JsonMapper;

public final class TheNulReplaysOfARequest {

  public static final char NUL = '\u0000';

  public static final String AUTHORIZATION = "Authorization";

  public static final String BASIC = "basic ";

  static final int THE_SHORTEST_VALUE_A_NUL_REPLACES_A_CHARACTER_INSIDE = 3;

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
    List<ANulReplay> replays = new ArrayList<>(theCredentialReplaysOf(recorded));
    String query = recorded.query();
    if (query != null) {
      for (APair pair : thePairsOf(query)) {
        replays.add(inTheQuery(recorded, query, pair, "query parameter name ", true));
        if (pair.carriesAValue()) {
          replays.add(inTheQuery(recorded, query, pair, "query parameter ", false));
        }
      }
    }
    String body = recorded.body();
    if (body != null && !body.isEmpty()) {
      replays.addAll(theBodyReplaysOf(recorded, body));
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

  private static String theMediaTypeOf(ARecordedWireRequest recorded) {
    String type = recorded.header("Content-Type");
    return type == null ? "" : type.toLowerCase(Locale.ROOT).split(";", 2)[0].strip();
  }

  private static List<ANulReplay> theCredentialReplaysOf(ARecordedWireRequest recorded) {
    String sent = recorded.header(AUTHORIZATION);
    if (sent == null || !sent.toLowerCase(Locale.ROOT).startsWith(BASIC)) {
      return List.of();
    }
    String credentials;
    try {
      credentials =
          new String(
              Base64.getDecoder().decode(sent.substring(BASIC.length()).strip()),
              StandardCharsets.UTF_8);
    } catch (IllegalArgumentException notBase64) {
      return List.of();
    }
    String scheme = sent.substring(0, BASIC.length());
    int colon = credentials.indexOf(':');
    if (colon < 0) {
      return List.of(
          withCredentials(recorded, "Basic credentials", scheme, withANulInside(credentials)));
    }
    String userId = credentials.substring(0, colon);
    String password = credentials.substring(colon + 1);
    return List.of(
        withCredentials(recorded, "Basic user id", scheme, withANulInside(userId) + ":" + password),
        withCredentials(
            recorded, "Basic password", scheme, userId + ":" + withANulInside(password)));
  }

  private static ANulReplay withCredentials(
      ARecordedWireRequest recorded, String where, String scheme, String credentials) {
    SequencedMap<String, String> headers = new LinkedHashMap<>();
    for (Map.Entry<String, String> carried : recorded.headers().entrySet()) {
      headers.put(
          carried.getKey(),
          carried.getKey().equalsIgnoreCase(AUTHORIZATION)
              ? scheme
                  + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8))
              : carried.getValue());
    }
    return new ANulReplay(where, recorded.method(), recorded.path(), headers, recorded.body());
  }

  private List<ANulReplay> theBodyReplaysOf(ARecordedWireRequest recorded, String body) {
    List<ANulReplay> replays = new ArrayList<>();
    if (isAForm(recorded)) {
      for (APair pair : thePairsOf(body)) {
        replays.add(inTheForm(recorded, body, pair, "form field name ", true));
        if (pair.carriesAValue()) {
          replays.add(inTheForm(recorded, body, pair, "form field ", false));
        }
      }
      return List.copyOf(replays);
    }
    if (isJson(recorded)) {
      for (AJsonString string : theStringsOf(body)) {
        replays.add(
            new ANulReplay(
                string.where(),
                recorded.method(),
                recorded.path(),
                recorded.headers(),
                body.substring(0, string.from())
                    + json.writeValueAsString(withANulInside(string.value()))
                    + body.substring(string.to())));
      }
      return List.copyOf(replays);
    }
    throw new IllegalStateException(
        A_BODY_NO_NUL_CAN_BE_PLACED_IN
            + recorded.header("Content-Type")
            + " on "
            + recorded.said());
  }

  private static ANulReplay inTheQuery(
      ARecordedWireRequest recorded, String query, APair pair, String where, boolean inTheName) {
    return new ANulReplay(
        where + pair.name(),
        recorded.method(),
        recorded.route() + "?" + withANulIn(query, pair, inTheName),
        recorded.headers(),
        recorded.body());
  }

  private static ANulReplay inTheForm(
      ARecordedWireRequest recorded, String body, APair pair, String where, boolean inTheName) {
    return new ANulReplay(
        where + pair.name(),
        recorded.method(),
        recorded.path(),
        recorded.headers(),
        withANulIn(body, pair, inTheName));
  }

  private record APair(int at, String raw) {

    boolean carriesAValue() {
      return raw.indexOf('=') >= 0;
    }

    String rawName() {
      int equals = raw.indexOf('=');
      return equals < 0 ? raw : raw.substring(0, equals);
    }

    String rawValue() {
      int equals = raw.indexOf('=');
      return equals < 0 ? "" : raw.substring(equals + 1);
    }

    String name() {
      return URLDecoder.decode(rawName(), StandardCharsets.UTF_8);
    }

    String value() {
      return URLDecoder.decode(rawValue(), StandardCharsets.UTF_8);
    }

    String withANulInItsName() {
      String name = URLEncoder.encode(withANulInside(name()), StandardCharsets.UTF_8);
      return carriesAValue() ? name + "=" + rawValue() : name;
    }

    String withANulInItsValue() {
      return rawName() + "=" + URLEncoder.encode(withANulInside(value()), StandardCharsets.UTF_8);
    }
  }

  private static List<APair> thePairsOf(String pairs) {
    List<APair> carried = new ArrayList<>();
    String[] split = pairs.split("&", -1);
    for (int at = 0; at < split.length; at++) {
      if (!split[at].isEmpty()) {
        carried.add(new APair(at, split[at]));
      }
    }
    return List.copyOf(carried);
  }

  private static String withANulIn(String pairs, APair placed, boolean inTheName) {
    String[] split = pairs.split("&", -1);
    split[placed.at()] = inTheName ? placed.withANulInItsName() : placed.withANulInItsValue();
    return String.join("&", split);
  }

  private record AJsonString(String where, String value, int from, int to) {}

  private List<AJsonString> theStringsOf(String body) {
    List<AJsonString> strings = new ArrayList<>();
    try (JsonParser parser = json.createParser(body)) {
      for (JsonToken token = parser.nextToken(); token != null; token = parser.nextToken()) {
        if (token != JsonToken.VALUE_STRING && token != JsonToken.PROPERTY_NAME) {
          continue;
        }
        int from = Math.toIntExact(parser.currentTokenLocation().getCharOffset());
        String pointer = parser.streamReadContext().pathAsPointer().toString();
        strings.add(
            new AJsonString(
                (token == JsonToken.PROPERTY_NAME ? "JSON key at " : "JSON string at ") + pointer,
                parser.getString(),
                from,
                theEndOfTheLiteralAt(body, from)));
      }
    }
    return List.copyOf(strings);
  }

  private static int theEndOfTheLiteralAt(String body, int opening) {
    int at = opening + 1;
    while (body.charAt(at) != '"') {
      at += body.charAt(at) == '\\' ? 2 : 1;
    }
    return at + 1;
  }
}
