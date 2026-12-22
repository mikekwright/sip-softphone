# Implementation

- Status: implemented, merged in mikekwright/sip-softphone#8 (2026-12-22)

## Scope

`runtime.config`: `ConfigLoader`, `SoftphoneConfig`, `Profile`, `Secret`, `ConfigException`; launcher argument handling.

## Steps

1. Write the key table and loader.
2. Write the profiles and secret rules.
3. Use the loader in both launchers.

## Verification

- `ConfigLoaderTest` covers precedence, environment names, unknown keys, prod secret rules, password files and TLS rejection.
