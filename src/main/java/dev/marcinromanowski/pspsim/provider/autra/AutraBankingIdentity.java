package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.spi.ProviderConfigurationRejectedException;
import java.util.Map;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

record AutraBankingIdentity(String accountUuid, String tenantId) {

  static final String ACCOUNT_UUID = "bankingAccountUuid";

  static final String TENANT_ID = "tenantId";

  static final String AN_ACCOUNT_UUID = "550e8400-e29b-41d4-a716-446655440000";

  static final String A_TENANT_ID = "016a5e60-651e-471f-9dcb-5a32ad0a53c4";

  private static final Pattern UUID_SHAPE =
      Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

  static @Nullable AutraBankingIdentity of(String prefix, Map<String, String> configuration) {
    String account = configuration.get(ACCOUNT_UUID);
    String tenant = configuration.get(TENANT_ID);
    boolean noAccount = account == null || account.isBlank();
    boolean noTenant = tenant == null || tenant.isBlank();
    if (noAccount && noTenant) {
      return null;
    }
    if (account == null || account.isBlank() || tenant == null || tenant.isBlank()) {
      throw new ProviderConfigurationRejectedException(
          prefix + ACCOUNT_UUID + " and " + TENANT_ID + " must be configured together");
    }
    if (!UUID_SHAPE.matcher(account).matches()) {
      throw invalidUuid(prefix + ACCOUNT_UUID);
    }
    if (!UUID_SHAPE.matcher(tenant).matches()) {
      throw invalidUuid(prefix + TENANT_ID);
    }
    return new AutraBankingIdentity(account, tenant);
  }

  private static ProviderConfigurationRejectedException invalidUuid(String property) {
    return new ProviderConfigurationRejectedException(
        property
            + " must be a canonical lowercase UUID: 8-4-4-4-12 hexadecimal digits, for example "
            + AN_ACCOUNT_UUID);
  }
}
