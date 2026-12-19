# Conversation Storage

## Why

Carries out *A user's history is a set of separate conversations*, *The advisor remembers only the
current conversation*, *A user can see their past conversations when they return*, *Each
conversation has a title the user can change*, *Conversations are private to the user who had them*
and *Conversations expire, and a user can delete theirs sooner* in
[conversation history](README.md). What is stored, and what is sent back to the model as context,
are two different things, and mixing them up either leaks context or loses it.

## How

### What is stored
The main API (Django) keeps conversations in PostgreSQL. A conversation belongs to one user and has
a title, when it was started and when it last had a message. Each exchange in it is stored as the
question, the answer, when it happened, which model answered and how many tokens it used. There are
no other copies: unlike holdings, conversations are deliberately not under change history, so a
delete really removes the text. (inferred)

### Starting a conversation
There is no empty conversation. Asking the first question is what creates one: the main API asks the
model first, and only if an answer comes back does it save the conversation and its first exchange
together, so a failed call leaves nothing behind. The title is the start of the first question, cut
at a word boundary, which costs no model call. (inferred)

### Context for each answer
A follow-up in an existing conversation is answered with that conversation's most recent exchanges
sent to the model, oldest first, ahead of the new question. Only a bounded number of recent
exchanges is sent, which keeps each call's cost flat however long the conversation runs; nothing
from the user's other conversations is ever included. After the answer is saved, the conversation's
last-message time moves forward, which is what orders the list. Renaming doesn't move it. (inferred)

### Reading, renaming, deleting
The list shows a user's conversations most recently active first; opening one returns its exchanges
oldest first. A user can rename a conversation's title and delete a conversation, which removes its
exchanges with it. Every one of these, like asking, starts from the signed-in user's own
conversations, so another user's conversation is simply not found (see
[ownership checks](../../accounts/data-ownership/ownership-checks.md)). Reading is never subject to
the question limit. (inferred)

### In the web app
The page shows the conversation list beside the open conversation. A follow-up question appears
in the conversation as soon as it's sent and is taken back if the request fails; a new conversation's answer
is stored straight into the web app's cache so opening it needs no second request. (inferred)

### Expiry
Nothing expires automatically today; see the requirement. The last-message time that expiry would
be measured from is already kept, for ordering the list. (inferred)

## Open questions

- **How should expiry run?** The requirement needs a recurring delete. Options: a scheduled one-shot
  job like the market-data refreshes, which keeps to *Recurring work runs as scheduled one-shot jobs*
  in the [design](../../design.md), or a check in the main API when the user next opens the page,
  which needs no schedule but leaves inactive users' conversations in place.
