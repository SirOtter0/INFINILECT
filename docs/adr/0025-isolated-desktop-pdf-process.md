# ADR 0025: Desktop PDF engine in a separate process

Status: accepted for v0.1.0 in PR #41. Extends [ADR 0024](0024-owned-bounded-local-pdf.md).

## Context

PDFBox and Java2D ran inside the Desktop application. Geometry limits do not bound
decompressed data or time, and three failures were reproduced with the previous engine:

- a 0.7 MiB file whose image stream expands to 700 MiB raised OutOfMemoryError with a
  512 MiB heap, in the process that also serves the library, downloads and other readers;
- a 2 KiB file with nested forms kept a render busy without end;
- interrupting that render had no effect, so leaving the page, opening another PDF and
  closing the application all waited for it.

Java offers no safe way to stop a thread or to give one library its own heap.

## Decision

Run PDFBox in one child process per open document, behind the existing `PdfEngine`
seam. `IsolatedPdfEngine` is the client and `PdfWorker` is the child. PdfReader,
PdfPreparer, progress and storage are unchanged.

- **Start.** A jpackage installation has no `java` executable, so the application
  relaunches its own launcher with `--pdf-worker`. `main` checks that argument before
  creating any interface, session or storage. Development runs and tests use `java`.
- **Memory.** The child has a 1 GiB heap. Exhausting it ends the child, which exits with
  its own code and is reported as LIMIT. A child that did not receive its limit refuses
  to work.
- **Time.** Opening and rendering have 120 seconds each. A cold first page took 48.7
  seconds on Windows Server, so the deadline only stops work that is really stuck.
- **Cancellation.** Leaving a page or closing a document interrupts the request. The
  child has one second to finish, which keeps it warm during quick page turns, and is
  then ended. The next render starts a new one from the same private spool.
- **Messages.** Length-prefixed binary frames travel over standard input and output, one
  request at a time. The client validates length, page count, geometry and raster size
  before allocating. An answer that does not match its request ends the child.
- **Lifetime.** A thread in the child reads its input at all times. When the application
  exits or crashes the pipe closes and the child ends, even during a stuck render.

## Consequences

Exhausting memory, crashing or hanging affects one page of one document. Closing the
application no longer waits for a stuck page. Opening a PDF starts a process: 0.3 to 0.8
seconds on the development computer, with up to two live children.

This is a separate failure domain, not a sandbox. The child keeps the permissions of the
user. The heap limit does not include native memory of the Java runtime.

Android is unchanged. PdfRenderer still runs inside the application, without a deadline
or a memory limit. Isolating it needs an Android service and tests on physical devices,
and is deferred.

On Windows, the jpackage launcher does not start from a folder whose path the system code
page cannot represent. This affects the whole application and predates this decision.
