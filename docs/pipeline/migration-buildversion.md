# Migrating from the `buildVersion` parameter

[Pipeline reference](README.md) · [Parameters](parameters.md) · [Deployment Binding](../concepts/deployment-binding.md)

Earlier versions of this plugin let a Jenkinsfile pass a manual `buildVersion:` string to
`configChainValidate` and `configChainSubstitute` to pin the config a build shipped with. That parameter is
removed. Any Jenkinsfile that still passes it no longer matches the step's parameters and must be edited.

## What changed

- **The `buildVersion` parameter is gone.** Nothing replaces it in your Jenkinsfile.
- **Build pinning is automatic and always on.** `configChainSubstitute` derives the pin key from the build
  itself (`run.getExternalizableId()`, the form `<jobFullName>#<buildNumber>`) and records the Deployment
  Binding for every run. There is no opt-in.
- **Rollback replay is unchanged in shape.** `redeployFromRun` still replays a run's frozen binding
  byte-identically. It takes the build number or `<jobFullName>#<buildNumber>`.

## How to migrate

1. Delete the `buildVersion:` argument from every `configChainValidate` and `configChainSubstitute` call.
   Keep every other argument as it is.
2. Replace any rollback that depended on your own version string with `redeployFromRun` set to the build
   whose config you want back.

Before:

```groovy
configChainSubstitute(file: 'app.json', useBase: true, buildVersion: 'release-2.4')
```

After:

```groovy
configChainSubstitute(file: 'app.json', useBase: true)
```

## Known limitation: bindings written under a manual key

Deployment Bindings written by earlier builds under a manual `buildVersion` string are keyed by that string.
`redeployFromRun` does not accept an arbitrary string, so such a binding may not be reachable from the new
parameter. Do not rely on replaying a build that was pinned under a manual key until this is confirmed for
your builds. If you need one, keep the build's own config file as a separate copy.
