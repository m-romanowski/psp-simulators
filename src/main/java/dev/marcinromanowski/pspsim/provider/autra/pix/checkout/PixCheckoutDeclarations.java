package dev.marcinromanowski.pspsim.provider.autra.pix.checkout;

import dev.marcinromanowski.pspsim.kernel.scenario.StoryKeyLifetime;
import dev.marcinromanowski.pspsim.kernel.spi.AFieldATesterFillsIn;
import dev.marcinromanowski.pspsim.kernel.spi.DeclaredOrigination;
import dev.marcinromanowski.pspsim.kernel.spi.MatchFact;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectKind;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderOperation;
import dev.marcinromanowski.pspsim.kernel.spi.ThePayerStep;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAcquiringOriginationFields;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraFields;
import java.util.List;
import java.util.Set;

final class PixCheckoutDeclarations {

  private PixCheckoutDeclarations() {}

  static final String PIX_INITIALIZE = "POST " + AutraPixCheckout.INITIALIZE_PATH;

  static final String PIX_CHECKOUT = "POST " + AutraPixCheckout.CHECKOUT_PATH;

  static final String THE_PIX =
      "the Pix Checkout payment the call creates, which provider autra names by the pixId it draws while answering"
          + " the checkout and which its acquiring webhooks carry in operationData.pixId, the same"
          + " value its correlation table equates with the Pix txid";

  static final String THE_PIX_SESSION =
      "the Pix Checkout session this call opens, which provider autra names by the merchant's documentId,"
          + " because initialize carries that field and nothing else and the transactionalToken it"
          + " answers with does not exist until the call has been decided";

  static final ProviderObjectKind A_PIX_CHECKOUT =
      new ProviderObjectKind(
          "a Pix Checkout payment",
          "A Pix Checkout payment is an acquiring payment a payer pays by copying the payload behind its"
              + " QR code into their own bank app. No card is involved anywhere in one, and autra"
              + " publishes no status endpoint for one — \"Sem endpoint público de status\", no"
              + " public status endpoint — so what moves one is the payer step and what reports"
              + " one is the callback the merchant receives.");

  private static final ThePayerStep THE_PAYER_PAYS_THE_QR_IN_THEIR_BANK_APP =
      new ThePayerStep.NoPageThisSimulatorServes(
          "Autra publishes no page for Pix Checkout. The payer copies the QR payload into their own bank"
              + " app, which is not a page anything here could serve, and the payer step on the"
              + " Payments screen stands in for that app.");

  private static final AFieldATesterFillsIn PIX_AMOUNT =
      AFieldATesterFillsIn.typed(
          AutraFields.AMOUNT,
          "amount to collect",
          true,
          "Autra publishes no minimum, no maximum and no limit on decimal places for a Pix at all,"
              + " and types the field as a number in units of the currency and never in cents."
              + " Refusing an amount that is not above zero is this simulator's own narrowing.",
          "99.90");

  private static final AFieldATesterFillsIn PIX_DESCRIPTION =
      AFieldATesterFillsIn.typed(
          AutraFields.DESCRIPTION,
          "what the payer sees in their bank app",
          false,
          "Autra publishes this as optional and says where it shows up: \"Aparece no app do banco"
              + " do pagador\".",
          "Pedido #1234");

  private static final AFieldATesterFillsIn PIX_ORDER_ID =
      AFieldATesterFillsIn.typed(
          AutraFields.ORDER_ID,
          "the merchant's own order reference",
          false,
          "Autra publishes this under a heading that says idempotency and then denies it: \"Nao e"
              + " tecnicamente uma chave de idempotencia (a API nao bloqueia 2 Pix com mesmo"
              + " orderId hoje), mas e a referencia cruzada que voce vai querer ter\". Two"
              + " checkouts under one orderId produce two QR codes here, because that is what"
              + " Autra does.",
          "pedido-abc-123");

  static final DeclaredOrigination ORIGINATION =
      new DeclaredOrigination(
          PIX_CHECKOUT,
          "Start a Pix Checkout payment",
          "A Pix Checkout payment waiting for its payer, PENDING with a copy-and-paste QR payload and an"
              + " expiresAt. Autra publishes no status endpoint for Pix Checkout at all — \"Sem"
              + " endpoint publico de status\" — so the payer step on the Payments screen"
              + " is what moves it to AUTHORIZED or EXPIRED, and the callback the merchant"
              + " would receive is what reports it."
              + AutraAcquiringOriginationFields.IT_IS_LISTED_ALREADY,
          THE_PAYER_PAYS_THE_QR_IN_THEIR_BANK_APP,
          List.of(
              PIX_AMOUNT, AutraAcquiringOriginationFields.CURRENCY, PIX_DESCRIPTION, PIX_ORDER_ID));

  static final List<ProviderOperation> OPERATIONS =
      List.of(
          new ProviderOperation(
              PIX_INITIALIZE,
              Set.of(MatchFact.MERCHANT_ID),
              THE_PIX_SESSION,
              StoryKeyLifetime.AN_IDENTIFIER_THE_OBJECT_KEEPS_FOR_LIFE),
          new ProviderOperation(
              PIX_CHECKOUT,
              Set.of(
                  MatchFact.MERCHANT_ID, MatchFact.ORDER_ID, MatchFact.AMOUNT, MatchFact.CURRENCY),
              THE_PIX,
              StoryKeyLifetime.AN_IDENTIFIER_THE_OBJECT_KEEPS_FOR_LIFE));
}
