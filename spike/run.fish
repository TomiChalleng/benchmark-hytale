#!/usr/bin/env fish
# Throwaway spike: runs the server once with only the spike plugin, on a fresh copy of the
# all-on world in tmpfs, and keeps the report and the server log in results/spike-<time>/.
# Run from the repository root after './gradlew :spike:jar'. Extra arguments go to the JVM,
# for example: spike/run.fish -Dspike.players=5 -Dspike.address=local
set -l server ~/hytale-servers/0.7.7
set -l world worlds/chunks-generation-all-on
set -l jar spike/build/libs/spike-fake-players.jar
set -l work /dev/shm/benchmark-hytale-spike
set -l results (pwd)/results/spike-(date +%Y-%m-%d_%H%M%S)

for f in $server/Server/HytaleServer.jar $server/Assets.zip $jar $world
    if not test -e $f
        echo "missing: $f"
        exit 1
    end
end

rm -rf $work
mkdir -p $work/mods $results
cp -r $world $work/universe
cp $jar $work/mods/
set -l repo (pwd)
cd $work
echo "server running (about 4 minutes); log in $work/server.log"
# stdin from /dev/null: the server's console reads stdin, and a process that reads the terminal
# outside the foreground is stopped by the system. --foreground lets Ctrl+C reach the server;
# -k 30 kills it if it has not shut down 30 s after the limit.
timeout --foreground -k 30 600 java -Xms8G -Xmx8G $argv -jar $server/Server/HytaleServer.jar --assets $server/Assets.zip \
    --auth-mode offline --bind 127.0.0.1:25599 --universe $work/universe --disable-file-watcher </dev/null >server.log 2>&1
set -l code $status
cd $repo
cp $work/server.log $results/
if test -f $work/spike-report.txt
    cp $work/spike-report.txt $results/
end
rm -rf $work
echo "server exit code: $code; results in $results"
if test -f $results/spike-report.txt
    cat $results/spike-report.txt
else
    echo "no spike-report.txt: see $results/server.log"
end
