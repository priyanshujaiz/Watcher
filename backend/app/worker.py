"""
Start a background worker:  python -m app.worker

Windows has no fork/posix_spawn, so there we use SimpleWorker (runs jobs in this process)
with a thread-based timer for job timeouts. Linux/macOS (and later the server) use the
normal forking Worker.
"""

import sys

from rq import Worker
from rq.timeouts import TimerDeathPenalty
from rq.worker import SimpleWorker

from app.jobs import get_queue, get_redis


def main() -> None:
    if sys.platform == "win32":
        worker = SimpleWorker([get_queue()], connection=get_redis())
        worker.death_penalty_class = TimerDeathPenalty
    else:
        worker = Worker([get_queue()], connection=get_redis())
    worker.work(with_scheduler=False)


if __name__ == "__main__":
    main()
