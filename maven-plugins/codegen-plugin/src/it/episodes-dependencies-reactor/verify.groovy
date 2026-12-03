// reactor build before package: the dependency is a directory, its episode is used as a binding file
File generated = new File(basedir, 'app/target/generated-sources/cxf')
assert new File(generated, 'acme/app/Bar.java').exists()
assert !new File(generated, 'acme/lib/Foo.java').exists()

println '[verify] episode of lib directory used: Foo not generated in app -> OK'
true
