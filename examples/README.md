# Examples

Runnable examples live in `src/test/kotlin/examples/Examples.kt` so Gradle compiles them with the test suite (they are not shipped in the jar). Each function reads `PAYSAFE_SECRET_KEY`; the `main` dispatches by name:

```bash
./gradlew -q testClasses
CP="build/classes/kotlin/main:build/classes/kotlin/test:$(./gradlew -q printTestClasspath)"
PAYSAFE_SECRET_KEY=paysafe_test_... java -cp "$CP" examples.ExamplesKt auth
java -cp "$CP" examples.ExamplesKt create-payment +255712340000
java -cp "$CP" examples.ExamplesKt verify-webhook      # self-test against the shared vector
```

Names: `auth`, `create-payment`, `get-payment`, `list-payments`, `refund`, `payment-link`, `control-number`, `transfer`, `webhook-endpoints`, `events`, `customers-and-balance`, `verify-webhook`.

`webhooks/KtorWebhook.kt` shows the same verification inside a Ktor server.
