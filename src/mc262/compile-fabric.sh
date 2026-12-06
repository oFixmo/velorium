#!/bin/bash
set -uo pipefail
cd "$(dirname "$0")/.."
JDK=~/workspace/toolchains/jdk-25.0.5.1+2/bin
MCLIBS=$(find port262/mclibs -name '*.jar' | sort | tr '\n' ':')
FAPI=$(find port262/fabric-extracted -name '*.jar' | sort | tr '\n' ':')
CP="port262/out/common:deps/asm-9.11.jar:deps/asm-tree-9.11.jar:deps/sponge-mixin.jar:deps/mixinextras-neoforge.jar:port262/sodium-fabric-0.9.2-mc26.2.jar:port262/client-26.2.jar:${MCLIBS%:}:deps/fabric-loader-0.20.1.jar:${FAPI%:}"
mkdir -p port262/out/fabric
# fabric set = shared fabric sources (they carry no 26.3-only API use beyond
# what the common rebind already handled; compile from the port tree copy)
find port262/src/dev/velorium/fabric -name '*.java' > port262/fabric.txt
$JDK/javac --release 25 -encoding UTF-8 -proc:none -nowarn -Xmaxerrs 100000 -cp "$CP" -d port262/out/fabric @port262/fabric.txt 2> port262/fabric-errors.txt
echo "exit=$? errors=$(grep -c 'error:' port262/fabric-errors.txt)"
grep 'error:' port262/fabric-errors.txt | head -20
