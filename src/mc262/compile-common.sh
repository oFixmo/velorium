#!/bin/bash
# 26.2 common-set compile check (iteration loop for the port).
set -uo pipefail
cd "$(dirname "$0")/.."
JDK=~/workspace/toolchains/jdk-25.0.5.1+2/bin
MCLIBS=$(find port262/mclibs -name '*.jar' | sort | tr '\n' ':')
CP="deps/asm-9.11.jar:deps/asm-tree-9.11.jar:deps/sponge-mixin.jar:deps/mixinextras-neoforge.jar:port262/sodium-fabric-0.9.2-mc26.2.jar:port262/client-26.2.jar:${MCLIBS%:}"
mkdir -p port262/out/common
find port262/src -name '*.java' ! -path '*/fabric/*' ! -path '*/neoforge/*' > port262/common.txt
$JDK/javac --release 25 -encoding UTF-8 -proc:none -nowarn -Xmaxerrs 100000 -cp "$CP" -d port262/out/common @port262/common.txt 2> port262/common-errors.txt
echo "exit=$? errors=$(grep -c 'error:' port262/common-errors.txt)"
grep 'error:' port262/common-errors.txt | sed 's/:.*//' | sort | uniq -c | sort -rn | head -45
