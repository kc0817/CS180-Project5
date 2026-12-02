#!/bin/sh
# Compile every .java file under src/ into out/, then run the Main class.
# Run from the project root: ./build.sh
javac -d out src/*.java && java -cp out src.Main
