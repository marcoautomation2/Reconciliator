# fileassociations

A Java library that changes which program a desk starts when a person double clicks a file, and which icon the screen shows for that file, on Windows, macOS and Linux; and that takes those changes away again.

- `guide.md`: how to use the library, with the example program as illustration.
- `fileassociations.jar`: the library, a Java module named `fileassociations`. It needs Java 22 or newer and no other library.
- `fileassociations/`: the source of the library and its tests.
- `csv_example/`: an example program, a small editor of CSV files that asks at its first start to open the files ending with `.csv`, and has a button "Unregister".
- `build/`: the programs that build and test everything. They need only a JDK.

```
java build/TestAll.java
java build/DeployExample.java
```

The folders `csv_example/jars` and `test_jars` hold the two libraries that the example program and the tests use: JSVG (MIT licence) and JUnit (Eclipse Public License 2.0).
