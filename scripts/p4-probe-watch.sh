#!/bin/sh
set -eu

HOST=/mnt/apkarchy-hostfs
REQUEST="$HOST/apkarchy-p4-probe.request"
RUNNING="$HOST/apkarchy-p4-probe.running"
RESULT="$HOST/apkarchy-p4-probe.result"
OUTPUT="$HOST/apkarchy-p4-probe.output"
READY="$HOST/apkarchy-p4-probe-service-ready"

printf 'ready=1\nservice=apkarchy-p4-probe-watch\n' > "$READY"
sync

while :; do
    if [ -f "$REQUEST" ] && [ ! -e "$RUNNING" ]; then
        mv "$REQUEST" "$RUNNING" 2>/dev/null || { sleep 0.1; continue; }
        format="$(awk -F= '$1 == "format" {print $2}' "$RUNNING")"
        id="$(awk -F= '$1 == "id" {print substr($0, index($0, "=")+1)}' "$RUNNING")"
        frames="$(awk -F= '$1 == "frames" {print $2}' "$RUNNING")"
        timeout_ms="$(awk -F= '$1 == "timeout_ms" {print $2}' "$RUNNING")"
        rc=2
        outcome=INVALID_REQUEST
        valid=1
        [ "$format" = "apkarchy-p4-probe-v1" ] || valid=0
        case "$id" in ""|*[!A-Za-z0-9._-]*) valid=0 ;; esac
        case "$frames" in 8|1000|10000) ;; *) valid=0 ;; esac
        case "$timeout_ms" in ''|*[!0-9]*) valid=0 ;; esac
        if [ "$valid" -eq 1 ] && [ "$timeout_ms" -ge 100 ] && [ "$timeout_ms" -le 30000 ]; then
            if [ -x "$HOST/apkarchy-wayland-probe" ]; then
                mkdir -p /run/apkarchy
                cp "$HOST/apkarchy-wayland-probe" /run/apkarchy/wayland-probe
                chmod 0755 /run/apkarchy/wayland-probe
                if /usr/bin/timeout --signal=TERM --kill-after=5 540s /run/apkarchy/wayland-probe \
                        --socket /run/apkarchy/wayland-0 --frames "$frames" \
                        --timeout-ms "$timeout_ms" > "$OUTPUT" 2>&1; then
                    rc=0
                    outcome=PASS
                else
                    rc=$?
                    outcome=FAIL
                fi
            else
                rc=127
                outcome=PROBE_BINARY_MISSING
            fi
        fi
        {
            printf 'id=%s\n' "$id"
            printf 'outcome=%s\n' "$outcome"
            printf 'exit_code=%s\n' "$rc"
            printf 'frames=%s\n' "$frames"
        } > "$RESULT.tmp"
        mv "$RESULT.tmp" "$RESULT"
        rm -f "$RUNNING"
        sync
    fi
    sleep 0.1
done
