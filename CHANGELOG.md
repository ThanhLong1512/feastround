# Changelog

## [0.4.0](https://github.com/ThanhLong1512/feastround/compare/v0.3.0...v0.4.0) (2026-12-29)


### Features

* **platform:** set the tenant on every database transaction ([#81](https://github.com/ThanhLong1512/feastround/issues/81)) ([9a07d74](https://github.com/ThanhLong1512/feastround/commit/9a07d7487a2b4508ae07de8b44d124b64860b1e1)), refs [#79](https://github.com/ThanhLong1512/feastround/issues/79)

## [0.3.0](https://github.com/ThanhLong1512/feastround/compare/v0.2.0...v0.3.0) (2026-12-28)


### Features

* **restaurant:** contract-first profile API with generated client ([#72](https://github.com/ThanhLong1512/feastround/issues/72)) ([d728ad1](https://github.com/ThanhLong1512/feastround/commit/d728ad130f689a897b293a42ae8f80a87aa5b517))

## [0.2.0](https://github.com/ThanhLong1512/feastround/compare/v0.1.0...v0.2.0) (2026-12-25)


### Features

* **gateway:** route each API resource to the service that owns it ([#62](https://github.com/ThanhLong1512/feastround/issues/62)) ([6c1178d](https://github.com/ThanhLong1512/feastround/commit/6c1178d446e9e22a65a415319bd28e9e548a4f86)), refs [#57](https://github.com/ThanhLong1512/feastround/issues/57)
* **gateway:** stop requests without a valid token at the edge ([#69](https://github.com/ThanhLong1512/feastround/issues/69)) ([84f53ed](https://github.com/ThanhLong1512/feastround/commit/84f53ed6afcc5935991938d078a8e65e6852007e)), refs [#67](https://github.com/ThanhLong1512/feastround/issues/67)
* **infra:** manage the Keycloak realm as code ([#59](https://github.com/ThanhLong1512/feastround/issues/59)) ([10c325f](https://github.com/ThanhLong1512/feastround/commit/10c325f809b80d4b96f9269756a3b64b6b060f64))
* **platform:** require gateway tokens and take the tenant from them ([#68](https://github.com/ThanhLong1512/feastround/issues/68)) ([b0eece3](https://github.com/ThanhLong1512/feastround/commit/b0eece333fda8fa7297fe6337205639977d3090c)), refs [#30](https://github.com/ThanhLong1512/feastround/issues/30)
* **platform:** scaffold restaurant, payment, floor and notification services ([#60](https://github.com/ThanhLong1512/feastround/issues/60)) ([2dc28e1](https://github.com/ThanhLong1512/feastround/commit/2dc28e1a8f44ad2befb9819a7f38aa17b1dcb05f)), refs [#28](https://github.com/ThanhLong1512/feastround/issues/28)


### Bug fixes

* **gateway:** call services with Apache HttpClient, not the JDK client ([#66](https://github.com/ThanhLong1512/feastround/issues/66)) ([713eb08](https://github.com/ThanhLong1512/feastround/commit/713eb08e535fe35e48c69ebecfd21a1be19bfec4)), refs [#65](https://github.com/ThanhLong1512/feastround/issues/65)
