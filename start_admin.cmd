@echo off
title Arena X — Rust Admin Command Center
cd /d "%~dp0admin-panel"
echo =======================================================
echo ⚡ Starting Arena X Rust Admin Engine on http://localhost:3000
echo 🛡️  Master Admin Command Center
echo =======================================================
cargo run --release
pause
