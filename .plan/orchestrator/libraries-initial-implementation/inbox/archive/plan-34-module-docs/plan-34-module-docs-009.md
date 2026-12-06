envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:42:50Z

component=git-store
category=bug
source=pr-comment finding cc555c (PR #109, coderabbit, resolved fixed)

# Extension guide did not say a CommitListener runs with its subscription lock held

## What happened

`git-store/doc/extending.adoc` described the `CommitListener` contract without the lock it runs under.
`ListenerDispatch.Subscription.deliver` and `StoreEvents.emit` call the listener with the subscription lock held, so a
listener that waits for a save, release or fetch of another thread that moves the subscribed branch deadlocks.

## Fix applied in the run

The contract now says a listener must not wait for such an operation of another thread, and that calling the store on
its own thread is safe.

## Rule

Every callback contract in an extension guide states which locks are held during the call and what the implementor
must therefore not wait for. Check `StoreEvents` and `ListenerDispatch` for each callback type documented.
