#!/bin/sh
set -eu

HOST=/mnt/apkarchy-hostfs
P4_REQUEST="$HOST/apkarchy-p4-probe.request"
P4_RUNNING="$HOST/apkarchy-p4-probe.running"
P4_RESULT="$HOST/apkarchy-p4-probe.result"
P4_OUTPUT="$HOST/apkarchy-p4-probe.output"
HYPR_REQUEST="$HOST/apkarchy-hyprland.request"
HYPR_RUNNING="$HOST/apkarchy-hyprland.running"
HYPR_RESULT="$HOST/apkarchy-hyprland.result"
RUNTIME=/var/tmp/apkarchy-hyprland
ALARM_UID=1000

printf 'ready=1\nservice=apkarchy-p4-probe-watch\n' > "$HOST/apkarchy-p4-probe-service-ready"
printf 'ready=1\nservice=apkarchy-p4-probe-watch\n' > "$HOST/apkarchy-hyprland-service-ready"
sync

run_hyprland_request() {
    mv "$HYPR_REQUEST" "$HYPR_RUNNING" 2>/dev/null || return 0
    id="$(awk -F= '$1 == "id" {print substr($0, index($0, "=")+1)}' "$HYPR_RUNNING")"
    format="$(awk -F= '$1 == "format" {print $2}' "$HYPR_RUNNING")"
    valid=1
    [ "$format" = "apkarchy-hyprland-launch-v1" ] || valid=0
    case "$id" in ""|*[!A-Za-z0-9._-]*) valid=0 ;; esac
    rc=2
    outcome=INVALID_REQUEST
    if [ "$valid" -eq 1 ]; then
        archive="$HOST/apkarchy-shm-runtime.tar.gz"
        manifest="$HOST/apkarchy-shm-runtime.manifest"
        launcher="$HOST/apkarchy-hyprland-first-frame.sh"
        forwarder="$HOST/apkarchy-wayland-image-forwarder"
        if [ ! -s "$archive" ] || [ ! -s "$manifest" ] || [ ! -x "$launcher" ] || [ ! -x "$forwarder" ]; then
            outcome=PAYLOAD_MISSING; rc=20
        fi
        if [ "$rc" -eq 2 ]; then
            grep -Fxq 'runtime_release_tag=shm-runtime-aq-886f6322-hy-c94ca9b5-r3' "$manifest" || { outcome=MANIFEST_RELEASE_MISMATCH; rc=21; }
            grep -Fq 'aquamarine_commit=886f6322db9b3f02f15e4e790ddc7616221dc5cc' "$manifest" || { outcome=MANIFEST_AQUAMARINE_MISMATCH; rc=22; }
            grep -Fq 'hyprland_commit=c94ca9b5d596b00e1d30559a7ec8c8c069fc4b7f' "$manifest" || { outcome=MANIFEST_HYPRLAND_MISMATCH; rc=23; }
            grep -Fxq 'hyprland_dependency_policy=non-glibc-closure-bundled' "$manifest" || { outcome=MANIFEST_DEPENDENCY_POLICY_MISMATCH; rc=23; }
            grep -Fxq 'hyprland_required_library=libhyprgraphics.so.8' "$manifest" || { outcome=MANIFEST_REQUIRED_LIBRARY_MISMATCH; rc=23; }
            grep -Fq 'memfd_create=absent' "$manifest" || { outcome=MANIFEST_MEMFD_POLICY_MISMATCH; rc=23; }
            expected="$(awk -F= '$1 == "archive_sha256" {print $2}' "$manifest")"
            actual="$(sha256sum "$archive" | awk '{print $1}')"
            if [ -z "$expected" ] || [ "$actual" != "$expected" ]; then outcome=ARCHIVE_SHA_MISMATCH; rc=24; fi
        fi
        if [ "$rc" -eq 2 ]; then
            marker="$RUNTIME/.apkarchy-runtime-r3.sha256"
            if [ -f "$marker" ] && [ "$(cat "$marker")" = "$actual" ] && [ -x "$RUNTIME/bin/Hyprland" ] && [ -f "$RUNTIME/lib/libhyprgraphics.so.8" ]; then
                outcome=RUNTIME_ALREADY_VERIFIED
            else
                tmp="$RUNTIME.extract.$$"
                rm -rf "$tmp"
                mkdir -p "$tmp"
                if tar -xzf "$archive" -C "$tmp" && [ -x "$tmp/apkarchy-shm-runtime/bin/Hyprland" ] && [ -f "$tmp/apkarchy-shm-runtime/lib/libhyprgraphics.so.8" ]; then
                    rm -rf "$RUNTIME"
                    mv "$tmp/apkarchy-shm-runtime" "$RUNTIME"
                    printf '%s\n' "$actual" > "$RUNTIME/.apkarchy-runtime-r3.sha256"
                    chmod -R a+rX "$RUNTIME"
                    outcome=RUNTIME_EXTRACTED
                else
                    rm -rf "$tmp"
                    outcome=RUNTIME_EXTRACTION_FAILED; rc=25
                fi
            fi
        fi
        if [ "$rc" -eq 2 ]; then
            install -m 0755 "$launcher" "$RUNTIME/apkarchy-hyprland-first-frame.sh"
            install -m 0755 "$forwarder" "$RUNTIME/apkarchy-wayland-image-forwarder"
            if ! id alarm >/dev/null 2>&1 || [ "$(id -u alarm)" -ne "$ALARM_UID" ]; then
                outcome=ALARM_UID_MISMATCH; rc=26
            else
                chown -R "$ALARM_UID:$ALARM_UID" "$RUNTIME"
                chmod 0755 "$RUNTIME" "$RUNTIME/apkarchy-hyprland-first-frame.sh" "$RUNTIME/apkarchy-wayland-image-forwarder"
                if command -v runuser >/dev/null 2>&1; then
                    if runuser -u alarm -- "$RUNTIME/apkarchy-hyprland-first-frame.sh" > "$HOST/apkarchy-hyprland.output" 2>&1; then
                        outcome=LAUNCH_EXITED_ZERO; rc=0
                    else
                        rc=$?; outcome=LAUNCH_FAILED
                    fi
                else
                    outcome=RUNUSER_MISSING; rc=127
                fi
            fi
        fi
    fi
    {
        printf 'id=%s\n' "$id"
        printf 'outcome=%s\n' "$outcome"
        printf 'exit_code=%s\n' "$rc"
        printf 'runtime=%s\n' "$RUNTIME"
        printf 'requested_uid=%s\n' "$ALARM_UID"
    } > "$HYPR_RESULT.tmp"
    mv "$HYPR_RESULT.tmp" "$HYPR_RESULT"
    rm -f "$HYPR_RUNNING"
    sync
}

while :; do
    if [ -f "$HYPR_REQUEST" ] && [ ! -e "$HYPR_RUNNING" ]; then
        run_hyprland_request
    fi
    if [ -f "$P4_REQUEST" ] && [ ! -e "$P4_RUNNING" ]; then
        mv "$P4_REQUEST" "$P4_RUNNING" 2>/dev/null || { sleep 0.1; continue; }
        format="$(awk -F= '$1 == "format" {print $2}' "$P4_RUNNING")"
        id="$(awk -F= '$1 == "id" {print substr($0, index($0, "=")+1)}' "$P4_RUNNING")"
        frames="$(awk -F= '$1 == "frames" {print $2}' "$P4_RUNNING")"
        timeout_ms="$(awk -F= '$1 == "timeout_ms" {print $2}' "$P4_RUNNING")"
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
                if /usr/bin/timeout --signal=TERM --kill-after=5 540s /run/apkarchy/wayland-probe --socket /run/apkarchy/wayland-0 --frames "$frames" --timeout-ms "$timeout_ms" > "$P4_OUTPUT" 2>&1; then
                    rc=0; outcome=PASS
                else
                    rc=$?; outcome=FAIL
                fi
            else
                rc=127; outcome=PROBE_BINARY_MISSING
            fi
        fi
        {
            printf 'id=%s\n' "$id"
            printf 'outcome=%s\n' "$outcome"
            printf 'exit_code=%s\n' "$rc"
            printf 'frames=%s\n' "$frames"
        } > "$P4_RESULT.tmp"
        mv "$P4_RESULT.tmp" "$P4_RESULT"
        rm -f "$P4_RUNNING"
        sync
    fi
    sleep 0.1
done
