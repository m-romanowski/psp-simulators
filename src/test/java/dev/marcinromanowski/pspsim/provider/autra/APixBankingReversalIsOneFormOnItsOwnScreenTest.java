package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.spi.AValueAFieldOffers;
import dev.marcinromanowski.pspsim.kernel.spi.DeclaredOrigination;
import dev.marcinromanowski.pspsim.provider.autra.pix.banking.AutraPixBanking;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class APixBankingReversalIsOneFormOnItsOwnScreenTest {

  private static final Path WHERE_THE_BANKING_SCREEN_IS_SHIPPED =
      Path.of("src", "main", "resources", "templates", "extensions", "autra", "pix-banking.html");

  private static final Pattern A_VALUE_DRAWN_BACK =
      Pattern.compile("typed\\.valueTypedFor\\('([^']*)', '([^']*)'\\)");

  private static final Pattern A_VALUE_A_STEP_DRAWS_BACK =
      Pattern.compile("typed\\.valueOf\\('([^']*)'\\)");

  private static final Pattern A_STEP_A_FORM_PERFORMS =
      Pattern.compile("name=\"step\" value=\"([^\"]+)\"");

  private static final Pattern A_FIELD_A_FORM_SENDS = Pattern.compile("name=\"field\\.([^\"]+)\"");

  private static final Pattern A_SUGGESTED_REASON =
      Pattern.compile("<option value=\"([A-Z_]+)\" label=\"([^\"]+)\"></option>");

  @Test
  void the_way_of_starting_a_reversal_is_named_by_the_words_on_the_button_that_starts_one() {
    DeclaredOrigination way =
        AutraOrigination.DECLARED
            .wayNamed(AutraPixBanking.reversalOrigination().name())
            .orElseThrow();

    assertThat(theBankingScreenThisBuildShips())
        .as(
            "a refusal of this form quotes the way of starting by this label, so a label the"
                + " screen does not carry hands a tester a refusal naming a button that is not"
                + " on the screen they are looking at")
        .contains("<button type=\"submit\">" + way.label() + "</button>")
        .contains("name=\"startedAs\" value=\"" + way.name() + "\"");
  }

  @Test
  void each_form_on_the_screen_sends_exactly_the_fields_its_way_of_starting_declares() {
    List<String> forms = theStartFormsOf(theBankingScreenThisBuildShips());

    assertThat(forms).hasSize(2);
    assertThat(theFieldsSentBy(forms.get(0)))
        .containsExactlyElementsOf(AutraPixBanking.origination().keys());
    assertThat(forms.get(0)).contains("value=\"" + AutraPixBanking.origination().name() + "\"");
    assertThat(theFieldsSentBy(forms.get(1)))
        .containsExactlyElementsOf(AutraPixBanking.reversalOrigination().keys());
    assertThat(forms.get(1))
        .contains("value=\"" + AutraPixBanking.reversalOrigination().name() + "\"");
  }

  @Test
  void every_value_drawn_back_into_a_form_is_read_for_the_way_that_form_starts() {
    for (String form : theStartFormsOf(theBankingScreenThisBuildShips())) {
      Matcher drawn = A_VALUE_DRAWN_BACK.matcher(form);
      List<String> read = new ArrayList<>();
      while (drawn.find()) {
        assertThat(form)
            .as(
                "two start forms on one screen read amount and idempotencyKey, so a value read for"
                    + " the other form's way fills a box the tester never submitted")
            .contains("name=\"startedAs\" value=\"" + drawn.group(1) + "\"");
        read.add(drawn.group(2));
      }
      assertThat(read).containsExactlyElementsOf(theFieldsSentBy(form));
    }
  }

  @Test
  void every_form_on_the_screen_starts_a_payment_or_performs_a_setup_step() {
    assertThat(theFormsOf(theBankingScreenThisBuildShips()))
        .as(
            "the checks on this screen read start forms and setup-step forms, so a form of a third"
                + " kind would be held to neither")
        .hasSize(4)
        .allSatisfy(
            form ->
                assertThat(form.contains("name=\"startedAs\"") != form.contains("name=\"step\""))
                    .as(form)
                    .isTrue());
  }

  @Test
  void a_setup_step_form_draws_back_only_what_it_sends_and_only_for_its_own_step_and_account() {
    List<String> forms =
        theFormsOf(theBankingScreenThisBuildShips()).stream()
            .filter(form -> form.contains("name=\"step\""))
            .toList();

    assertThat(forms).hasSize(2);
    List<String> steps = new ArrayList<>();
    for (String form : forms) {
      Matcher step = A_STEP_A_FORM_PERFORMS.matcher(form);
      assertThat(step.find()).isTrue();
      steps.add(step.group(1));
      Matcher drawn = A_VALUE_A_STEP_DRAWS_BACK.matcher(form);
      List<String> read = new ArrayList<>();
      while (drawn.find()) {
        read.add(drawn.group(1));
      }
      assertThat(read).containsExactlyElementsOf(theFieldsSentBy(form));
      if (!read.isEmpty()) {
        assertThat(form)
            .as(
                "every account on the screen draws this form, so a value read without naming the"
                    + " step and the account fills the boxes of an account the tester never"
                    + " submitted")
            .contains("typed.theAccountChosenFor('" + step.group(1) + "', setup.accountId)");
      }
    }
    assertThat(steps).containsExactly("pix-key", "pix-webhook");
  }

  @Test
  void the_reasons_suggested_on_the_screen_are_the_ones_the_way_of_starting_declares() {
    Matcher suggested = A_SUGGESTED_REASON.matcher(theBankingScreenThisBuildShips());
    List<AValueAFieldOffers> drawn = new ArrayList<>();
    while (suggested.find()) {
      drawn.add(new AValueAFieldOffers(suggested.group(1), suggested.group(2)));
    }

    assertThat(drawn)
        .containsExactlyElementsOf(
            AutraPixBanking.reversalOrigination().field("reason").orElseThrow().choices());
  }

  private static List<String> theFormsOf(String screen) {
    List<String> forms = new ArrayList<>();
    Matcher form = Pattern.compile("(?s)<form.*?</form>").matcher(screen);
    while (form.find()) {
      forms.add(form.group());
    }
    return List.copyOf(forms);
  }

  private static List<String> theStartFormsOf(String screen) {
    return theFormsOf(screen).stream().filter(form -> form.contains("name=\"startedAs\"")).toList();
  }

  private static List<String> theFieldsSentBy(String form) {
    Matcher field = A_FIELD_A_FORM_SENDS.matcher(form);
    List<String> sent = new ArrayList<>();
    while (field.find()) {
      sent.add(field.group(1));
    }
    return List.copyOf(sent);
  }

  private static String theBankingScreenThisBuildShips() {
    try {
      return Files.readString(WHERE_THE_BANKING_SCREEN_IS_SHIPPED);
    } catch (IOException unreadable) {
      throw new UncheckedIOException(unreadable);
    }
  }
}
