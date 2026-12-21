#!/bin/sh
# Starts the server as an unprivileged user.
#
# Docker creates a missing bind-mounted data folder (./data) as root, so the
# container starts as root, hands the data folder to PUID:PGID and then drops
# all privileges before Java starts. PUID/PGID default to 1000, the usual
# first user on ZimaOS, CasaOS and most Linux systems.
set -eu

DATA_DIR="${ZE_DATA_DIR:-/data}"
PUID="${PUID:-1000}"
PGID="${PGID:-1000}"

set -- java -cp "/opt/dist/lib/*" de.zeiterfassung.server.MainKt "$@"

if [ "$(id -u)" = "0" ]; then
    mkdir -p "$DATA_DIR"
    # Only walk the tree when something inside belongs to someone else.
    if [ -n "$(find "$DATA_DIR" \( ! -user "$PUID" -o ! -group "$PGID" \) -print -quit)" ]; then
        echo "Setting owner of $DATA_DIR to $PUID:$PGID"
        chown -R "$PUID:$PGID" "$DATA_DIR"
    fi
    export HOME="$DATA_DIR"
    exec setpriv --reuid="$PUID" --regid="$PGID" --clear-groups --inh-caps=-all -- "$@"
fi

# Started with "user:" in Compose or "docker run --user": run as that user.
if [ ! -w "$DATA_DIR" ]; then
    echo "ERROR: $DATA_DIR is not writable for user $(id -u):$(id -g)." >&2
    echo "Fix the owner of the data folder on the host, or remove the \"user:\" setting." >&2
    exit 1
fi
exec "$@"
