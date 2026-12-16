package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.kernel.spi.ConfiguredAccount;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderConfigurationRejectedException;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIncubatingFeature;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AutraMerchantOwnerAndIncubationTest {

  private static final TestRunId RUN = TestRunId.of("autra-owner-and-incubation");
  private static final String PREFIX = "accounts[0].configuration.";
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final String TENANT = "016a5e60-651e-471f-9dcb-5a32ad0a53c4";

  @Test
  void a_banking_account_keeps_its_owner_stripped_and_discloses_it() {
    AutraMerchant account = banking(Map.of("ownerId", "  owner 7  "));

    assertThat(account.ownerId()).isEqualTo("owner 7");
    assertThat(account.disclosure().disclosed()).containsEntry("ownerId", List.of("owner 7"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "   "})
  void a_banking_account_with_a_blank_owner_is_refused(String blank) {
    assertThatThrownBy(() -> banking(Map.of("ownerId", blank)))
        .isInstanceOf(ProviderConfigurationRejectedException.class)
        .hasMessage(
            PREFIX
                + "ownerId is required together with bankingAccountUuid and tenantId, because"
                + " Autra sends it in every Pix Banking reversal event");
  }

  @Test
  void a_banking_account_without_an_owner_is_refused() {
    Map<String, String> values = new LinkedHashMap<>();
    values.put("bankingAccountUuid", BANK);
    values.put("tenantId", TENANT);
    values.put("documentId", "12345678000190");

    assertThatThrownBy(() -> account(values))
        .isInstanceOf(ProviderConfigurationRejectedException.class)
        .hasMessage(
            PREFIX
                + "ownerId is required together with bankingAccountUuid and tenantId, because"
                + " Autra sends it in every Pix Banking reversal event");
  }

  @Test
  void a_banking_account_without_a_document_is_refused() {
    Map<String, String> values = new LinkedHashMap<>();
    values.put("bankingAccountUuid", BANK);
    values.put("tenantId", TENANT);
    values.put("ownerId", "owner-1");

    assertThatThrownBy(() -> account(values))
        .isInstanceOf(ProviderConfigurationRejectedException.class)
        .hasMessage(
            PREFIX
                + "documentId is required by provider autra, because it names the acquiring"
                + " merchant and is the userDocument Autra sends in every Pix Banking reversal"
                + " event");
  }

  @Test
  void an_account_without_banking_names_no_owner_and_has_none_to_name() {
    AutraMerchant account = account(Map.of("documentId", "12345678000190"));

    assertThat(account.ownerId()).isNull();
    assertThat(account.disclosure().disclosed()).containsEntry("ownerId", List.of());
    assertThatThrownBy(account::bankingOwner)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage(
            "a configured Banking account names its ownerId, and this account configures no"
                + " Banking");
  }

  @Test
  void a_banking_account_names_its_owner_to_banking() {
    assertThat(banking(Map.of("ownerId", " owner 9 ")).bankingOwner()).isEqualTo("owner 9");
  }

  @Test
  void an_owner_without_a_banking_account_is_refused() {
    assertThatThrownBy(() -> account(Map.of("documentId", "12345678000190", "ownerId", "owner-1")))
        .isInstanceOf(ProviderConfigurationRejectedException.class)
        .hasMessage(
            PREFIX
                + "ownerId names the owner of the Banking account, so it is configured only"
                + " together with bankingAccountUuid and tenantId");
  }

  @Test
  void an_account_that_lists_nothing_incubates_nothing_and_discloses_nothing() {
    AutraMerchant account = banking(Map.of());

    assertThat(account.incubating()).isEmpty();
    assertThat(account.ownerId()).isEqualTo("owner-0001");
    assertThat(account.disclosure().disclosed()).containsEntry("incubating", List.of());
  }

  @Test
  void the_listed_features_are_read_and_disclosed_in_the_order_this_simulator_names_them() {
    AutraMerchant account =
        banking(Map.of("incubating", " reversal-event-filter , reversal-correlation,"));

    assertThat(account.incubating())
        .containsExactlyInAnyOrder(
            AutraIncubatingFeature.REVERSAL_CORRELATION,
            AutraIncubatingFeature.REVERSAL_EVENT_FILTER);
    assertThat(account.disclosure().disclosed())
        .containsEntry("incubating", List.of("reversal-correlation,reversal-event-filter"));
  }

  @Test
  void an_unknown_feature_is_refused_naming_the_property_and_the_features_it_takes() {
    assertThatThrownBy(() -> banking(Map.of("incubating", "reversal-correlation,pix-automatico")))
        .isInstanceOf(ProviderConfigurationRejectedException.class)
        .hasMessage(
            PREFIX
                + "incubating names pix-automatico, which is no feature provider autra has"
                + " announced and this simulator incubates. It takes these, separated by commas:"
                + " reversal-correlation,reversal-event-filter");
  }

  @Test
  void the_form_offers_the_owner_beside_the_banking_identity_and_the_features_last() {
    List<String> keys = AutraMerchant.ACCOUNT_FIELDS.keys();

    assertThat(keys.get(keys.indexOf("tenantId") + 1)).isEqualTo("ownerId");
    assertThat(keys.getLast()).isEqualTo("incubating");
    assertThat(AutraMerchant.CONFIGURATION_KEYS).contains("ownerId", "incubating");
  }

  @Test
  void a_feature_incubated_without_a_banking_account_is_refused_and_an_empty_list_is_not() {
    assertThatThrownBy(
            () ->
                account(
                    Map.of("documentId", "12345678000190", "incubating", "reversal-correlation")))
        .isInstanceOf(ProviderConfigurationRejectedException.class)
        .hasMessage(
            PREFIX
                + "incubating names features of a Banking account, so it is configured only"
                + " together with bankingAccountUuid and tenantId");
    assertThat(account(Map.of("documentId", "12345678000190", "incubating", " , ")).incubating())
        .isEmpty();
  }

  private static AutraMerchant banking(Map<String, String> overrides) {
    Map<String, String> values = new LinkedHashMap<>();
    values.put("bankingAccountUuid", BANK);
    values.put("tenantId", TENANT);
    values.put("documentId", "12345678000190");
    values.put("ownerId", "owner-0001");
    values.putAll(overrides);
    return account(values);
  }

  private static AutraMerchant account(Map<String, String> values) {
    Map<String, String> declared = new LinkedHashMap<>(values);
    declared.put("clientId", "synthetic-client");
    declared.put("clientSecret", "synthetic-secret");
    return AutraMerchant.of(PREFIX, RUN, new ConfiguredAccount("merchant", declared));
  }
}
