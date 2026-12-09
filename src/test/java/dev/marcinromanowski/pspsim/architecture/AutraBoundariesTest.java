package dev.marcinromanowski.pspsim.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.util.Set;

@AnalyzeClasses(
    packages = "dev.marcinromanowski.pspsim.provider.autra",
    importOptions = ImportOption.DoNotIncludeTests.class)
class AutraBoundariesTest {

  private static final String AUTRA = "dev.marcinromanowski.pspsim.provider.autra";
  private static final String PROTOCOL = AUTRA + ".protocol";
  private static final String ACQUIRING = AUTRA + ".acquiring";
  private static final String CHECKOUT = AUTRA + ".pix.checkout";
  private static final String BANKING = AUTRA + ".pix.banking";
  private static final Set<String> CHECKOUT_CONTRACTS =
      Set.of(
          "AutraPixCheckout",
          "PixCheckoutAccounts",
          "PixCheckoutSessions",
          "PixCheckoutCallbackConfiguration");
  private static final Set<String> BANKING_CONTRACTS =
      Set.of(
          BANKING + ".AutraPixBanking",
          BANKING + ".PixBankingAccounts",
          BANKING + ".PixBankingAccounts$Account",
          BANKING + ".PixBankingSecrets",
          BANKING + ".PixBankingSecrets$Active");

  @ArchTest
  static final ArchRule banking_uses_only_protocol_within_autra =
      noClasses()
          .that()
          .resideInAPackage(BANKING + "..")
          .should()
          .dependOnClassesThat(autraOutside(Set.of(BANKING, PROTOCOL), Set.of()));

  @ArchTest
  static final ArchRule banking_exposes_only_its_facade_and_ports =
      classes()
          .that()
          .resideInAPackage(BANKING + "..")
          .and()
          .haveSimpleNameNotStartingWith("package-info")
          .and(
              DescribedPredicate.describe(
                  "are Banking implementation types",
                  type -> !BANKING_CONTRACTS.contains(type.getName())))
          .should()
          .notBePublic();

  @ArchTest
  static final ArchRule banking_internals_are_used_only_locally =
      noClasses()
          .that()
          .resideOutsideOfPackage(BANKING + "..")
          .should()
          .dependOnClassesThat(
              DescribedPredicate.describe(
                  "are Banking implementation types",
                  type ->
                      type.getPackageName().startsWith(BANKING)
                          && !BANKING_CONTRACTS.contains(type.getName())));

  @ArchTest
  static final ArchRule protocol_has_no_dependency_on_an_autra_flow =
      noClasses()
          .that()
          .resideInAPackage(PROTOCOL + "..")
          .should()
          .dependOnClassesThat(autraOutside(Set.of(PROTOCOL), Set.of()));

  @ArchTest
  static final ArchRule acquiring_uses_only_protocol_within_autra =
      noClasses()
          .that()
          .resideInAPackage(ACQUIRING + "..")
          .should()
          .dependOnClassesThat(autraOutside(Set.of(ACQUIRING, PROTOCOL), Set.of()));

  @ArchTest
  static final ArchRule checkout_uses_shared_contracts_and_provider_identity =
      noClasses()
          .that()
          .resideInAPackage(CHECKOUT + "..")
          .should()
          .dependOnClassesThat(
              autraOutside(
                  Set.of(CHECKOUT, ACQUIRING, PROTOCOL), Set.of(AUTRA + ".AutraIdentity")));

  @ArchTest
  static final ArchRule checkout_exposes_only_its_facade_and_ports =
      classes()
          .that()
          .resideInAPackage(CHECKOUT + "..")
          .and()
          .haveSimpleNameNotStartingWith("package-info")
          .and(
              DescribedPredicate.describe(
                  "are implementation types",
                  type -> !CHECKOUT_CONTRACTS.contains(type.getSimpleName())))
          .should()
          .notBePublic();

  @ArchTest
  static final ArchRule checkout_internals_are_used_only_locally =
      noClasses()
          .that()
          .resideOutsideOfPackage(CHECKOUT + "..")
          .should()
          .dependOnClassesThat(
              DescribedPredicate.describe(
                  "are checkout implementation types",
                  type ->
                      type.getPackageName().startsWith(CHECKOUT)
                          && !CHECKOUT_CONTRACTS.contains(type.getSimpleName())));

  @ArchTest
  static final ArchRule banking_does_not_depend_on_checkout_or_acquiring =
      noClasses()
          .that()
          .resideInAPackage(BANKING + "..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(CHECKOUT + "..", ACQUIRING + "..")
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule banking_identity_and_wire_errors_do_not_use_acquiring_or_checkout =
      noClasses()
          .that()
          .haveNameMatching(AUTRA + "\\.(AutraBankingIdentity|AutraBankingWireFaults)")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(CHECKOUT + "..", ACQUIRING + "..");

  @ArchTest
  static final ArchRule card_storage_does_not_own_the_exchange_log =
      noClasses()
          .that()
          .haveNameMatching(AUTRA + "\\.(AutraPayments|JdbcAutraPayments)")
          .should()
          .dependOnClassesThat()
          .haveNameMatching(".*(KeyedExchange.*|KeyedObservation|RecordedKeyedRequest)");

  @ArchTest
  static final ArchRule exchange_storage_does_not_depend_on_cards =
      noClasses()
          .that()
          .haveNameMatching(AUTRA + "\\.(AutraKeyedExchanges|JdbcAutraKeyedExchanges)")
          .should()
          .dependOnClassesThat()
          .haveNameMatching(
              AUTRA + "\\.(AutraPayments|JdbcAutraPayments|AutraPayment|AutraOrderClaim)");

  private static DescribedPredicate<JavaClass> autraOutside(
      Set<String> allowedPackages, Set<String> allowedClasses) {
    return DescribedPredicate.describe(
        "belong to another Autra area",
        type -> {
          String owner = type.getPackageName();
          return owner.startsWith(AUTRA)
              && !allowedClasses.contains(type.getName())
              && allowedPackages.stream()
                  .noneMatch(allowed -> owner.equals(allowed) || owner.startsWith(allowed + "."));
        });
  }
}
