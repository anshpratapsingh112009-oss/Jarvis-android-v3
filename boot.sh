#!/data/data/com.termux/files/usr/bin/bash
termux-wake-lock
pkill -9 python 2>/dev/null
cd ~/stark_omni_core
echo "⚡ STARK OMNI-CORE Initializing..."
while true; do
    python main.py
    echo "⚠️ Core restarted by Self-Healing Watchdog in 2s..."
    sleep 2
done
