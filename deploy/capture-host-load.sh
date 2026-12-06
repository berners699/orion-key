#!/usr/bin/env bash
# Linux 只读短期采样；用 nohup 在私密目录写日志，不操作业务容器。
set -u
exec 9>"${ORION_DIAG_LOCK:-/opt/orion-diagnostics/capture.lock}"
flock -n 9 || { echo '已有采样任务运行，本次退出。'; exit 1; }
for ((sample=0; sample<240; sample++)); do
  date -Is
  uptime
  free -m
  vmstat 1 2 | tail -1
  # 保留第二帧（当前区间），含 CPU 汇总和占用最高的进程。
  top -b -n 2 -d 1 -w 160 | awk '/^top -/ {frame++} frame==2 {if (lines++<22) print}'
  if ((sample % 4 == 0)); then
    timeout 10s docker stats --no-stream --format '容器={{.Name}} CPU={{.CPUPerc}} 内存={{.MemUsage}} 进程数={{.PIDs}}' || true
  fi
  sleep 28
done
