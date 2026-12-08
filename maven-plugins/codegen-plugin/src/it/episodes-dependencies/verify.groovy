// with useDependenciesAsEpisodes the type provided by the lib dependency is not generated again
File enabled = new File(basedir, 'app/target/generated-sources/cxf')
assert new File(enabled, 'acme/app/Bar.java').exists()
assert !new File(enabled, 'acme/lib/Foo.java').exists()

// the plugin level flag is true but the wsdlOption disables it: the type is generated
File disabled = new File(basedir, 'app-disabled/target/generated-sources/cxf')
assert new File(disabled, 'acme/app/Bar.java').exists()
assert new File(disabled, 'acme/lib/Foo.java').exists()

// scopes follow the compile classpath: provided is used, runtime is not
File provided = new File(basedir, 'app-provided/target/generated-sources/cxf')
assert new File(provided, 'acme/app/Bar.java').exists()
assert !new File(provided, 'acme/lib/Foo.java').exists()
File runtime = new File(basedir, 'app-runtime/target/generated-sources/cxf')
assert new File(runtime, 'acme/lib/Foo.java').exists()

println '[verify] episode of lib used: Foo not generated in app, generated in app-disabled -> OK'
true
