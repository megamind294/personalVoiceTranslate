#include <pthread.h>
#include <sched.h>
#include <errno.h>
// Bionic lacks pthread_setaffinity_np. CT2 never requests affinity by default.
#define pthread_setaffinity_np(...) ENOTSUP
