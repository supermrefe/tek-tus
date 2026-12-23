#!/usr/bin/env bash
# Bir testi görünmez masaüstünde çalıştırır: bash testler/gizli.sh guvenlik.mjs
cd "$(dirname "$0")/.." && export MSYS_NO_PATHCONV=1 && mkdir -p bin
[ bin/gizli.exe -nt testler/gizli.cs ] || "/c/Program Files (x86)/Microsoft Visual Studio/2022/BuildTools/MSBuild/Current/Bin/Roslyn/csc.exe" /nologo /out:bin/gizli.exe /langversion:latest testler/gizli.cs || exit 1
exec bin/gizli.exe node "testler/$1" "${@:2}"
