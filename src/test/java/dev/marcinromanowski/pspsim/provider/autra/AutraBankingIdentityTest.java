package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.kernel.spi.ConfiguredAccount;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderConfigurationRejectedException;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class AutraBankingIdentityTest {

  private static final TestRunId RUN = TestRunId.of("autra-banking-identity");
  private static final String ACCOUNT = "merchant";
  private static final String PREFIX = "accounts[0].configuration.";
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final String TENANT = "016a5e60-651e-471f-9dcb-5a32ad0a53c4";

  @Test
  void banking_has_its_own_account_and_tenant_without_inventing_an_acquiring_document() {
    AutraMerchant account = banking(Map.of());

    assertThat(account.banking()).isEqualTo(new AutraBankingIdentity(BANK, TENANT));
    assertThat(account.documentId()).isNull();
    assertThat(account.disclosure().disclosed())
        .containsEntry("bankingAccountUuid", List.of(BANK))
        .containsEntry("tenantId", List.of(TENANT))
        .containsEntry("documentId", List.of());
    assertThatThrownBy(account::acquiringAccount)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("must reject an account without documentId");
  }

  @Test
  void both_flows_can_be_configured_on_the_same_credential() {
    AutraMerchant account = banking(Map.of("documentId", "12345678000190"));

    assertThat(account.acquiringAccount().documentId()).isEqualTo("12345678000190");
    assertThat(account.disclosure().disclosed())
        .containsEntry("documentId", List.of("12345678000190"));
    assertThat(account.banking()).isEqualTo(new AutraBankingIdentity(BANK, TENANT));
  }

  @Test
  void an_acquiring_only_account_discloses_no_banking_identity() {
    AutraMerchant account = account(Map.of("documentId", "12345678000190"));

    assertThat(account.banking()).isNull();
    assertThat(account.disclosure().disclosed())
        .containsEntry("bankingAccountUuid", List.of())
        .containsEntry("tenantId", List.of());
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "   "})
  void an_optional_blank_document_does_not_create_an_acquiring_merchant(String blank) {
    assertThat(banking(Map.of("documentId", blank)).documentId()).isNull();
  }

  @Test
  void banking_does_not_make_an_invalid_acquiring_document_valid() {
    assertThatThrownBy(() -> banking(Map.of("documentId", "12.345")))
        .isInstanceOf(ProviderConfigurationRejectedException.class)
        .hasMessageStartingWith(PREFIX + "documentId must match");
  }

  @Test
  void an_account_must_configure_at_least_one_of_the_two_areas() {
    assertThatThrownBy(() -> account(Map.of()))
        .isInstanceOf(ProviderConfigurationRejectedException.class)
        .hasMessageContaining("documentId is required unless bankingAccountUuid and tenantId");
  }

  @ParameterizedTest
  @ValueSource(strings = {"bankingAccountUuid", "tenantId"})
  void a_banking_identity_cannot_be_configured_one_half_at_a_time(String missing) {
    Map<String, String> declared =
        new LinkedHashMap<>(Map.of("bankingAccountUuid", BANK, "tenantId", TENANT));
    declared.remove(missing);

    assertThatThrownBy(() -> account(declared))
        .isInstanceOf(ProviderConfigurationRejectedException.class)
        .hasMessage(PREFIX + "bankingAccountUuid and tenantId must be configured together");
  }

  @ParameterizedTest
  @CsvSource({"bankingAccountUuid,''", "bankingAccountUuid,'  '", "tenantId,''", "tenantId,'  '"})
  void a_blank_half_is_also_an_incomplete_banking_identity(String field, String blank) {
    assertThatThrownBy(() -> banking(Map.of(field, blank)))
        .isInstanceOf(ProviderConfigurationRejectedException.class)
        .hasMessageContaining("must be configured together");
  }

  @Test
  void two_blank_banking_fields_leave_an_acquiring_only_configuration() {
    assertThat(
            account(Map.of("documentId", "123", "bankingAccountUuid", " ", "tenantId", ""))
                .banking())
        .isNull();
  }

  @ParameterizedTest
  @CsvSource({
    "bankingAccountUuid,not-a-uuid",
    "tenantId,not-a-uuid",
    "bankingAccountUuid,550E8400-E29B-41D4-A716-446655440000",
    "tenantId,1-1-1-1-1",
    "bankingAccountUuid,550e8400-e29b-41d4-a716-4466554400000",
    "tenantId,550e8400-e29b-41d4-a716-44665544000g"
  })
  void banking_identifiers_have_one_canonical_shape(String field, String invalid) {
    assertThatThrownBy(() -> banking(Map.of(field, invalid)))
        .isInstanceOf(ProviderConfigurationRejectedException.class)
        .hasMessageStartingWith(PREFIX + field + " must be a canonical lowercase UUID");
  }

  @Test
  void only_the_client_credentials_are_unconditionally_required_by_the_form() {
    assertThat(AutraMerchant.ACCOUNT_FIELDS.fields())
        .filteredOn(field -> field.required())
        .extracting(field -> field.key())
        .containsExactly("clientId", "clientSecret");
  }

  private static AutraMerchant banking(Map<String, String> overrides) {
    Map<String, String> values =
        new LinkedHashMap<>(Map.of("bankingAccountUuid", BANK, "tenantId", TENANT));
    values.putAll(overrides);
    return account(values);
  }

  private static AutraMerchant account(Map<String, String> values) {
    Map<String, String> declared = new LinkedHashMap<>(values);
    declared.put("clientId", "synthetic-client");
    declared.put("clientSecret", "synthetic-secret");
    return AutraMerchant.of(PREFIX, RUN, new ConfiguredAccount(ACCOUNT, declared));
  }
}
