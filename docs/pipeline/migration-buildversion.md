# Migrating from the `buildVersion` parameter

[Pipeline reference](README.md) · [Parameters](parameters.md) · [Deployment Binding](../concepts/deployment-binding.md)

Pre-release development builds of this plugin accepted a manual `buildVersion:` string on
`configChainValidate` and `configChainSubstitute` to pin the config a build shipped with. The parameter was
removed on 2026-09-03, before the first release (v0.1.0), so no released version had it. Any Jenkinsfile that
still passes it no longer matches the step's parameters and must be edited.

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

This applies only to Deployment Bindings recorded on a development controller by pre-release builds under a
manual `buildVersion` string. Those bindings are keyed by that literal string, and `redeployFromRun` never
matches a literal key, so such a build cannot be replayed. No released installation can hold such a binding,
and bindings written by released versions are keyed by the Run identity and are not affected. If you need the
config of such a development build, keep the build's own config file as a separate copy.
