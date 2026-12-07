# FileAssociations

A Java library that tells the desk of a person which files a program opens and which icon those files show, on Windows, macOS and Linux, and that takes all of that away again without a trace.

- `guide.md`: how to use the library, with the example program as illustration, and what the library leaves on a machine.
- `fileassociations.jar`: the library, a Java module named `reconciliator`. It needs Java 22 or newer and no other library.
- `reconciliator/`: the source of the library and its tests.
- `csv_example/`: an example program, a small editor of CSV files that registers itself for `.csv` at every start and has a button "Unregister".
- `build/`: the programs that build and test everything. They need only a JDK.

```
java build/TestAll.java
java build/DeployExample.java
```

The folders `csv_example/jars` and `test_jars` hold the two libraries that the example program and the tests use: JSVG (MIT licence) and JUnit (Eclipse Public License 2.0).
