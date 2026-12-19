# Model Calls

## Why

Carries out the choice in the [advisor README](README.md) to answer with an open-weight model on AWS
Bedrock, called from the main API with the host's own identity, and with a model that can be changed
without changing code, and supplies the per-call token counts that *Spend has a hard ceiling*
relies on. It explains what happens between a question arriving and an answer being
saved, and how each way that can go wrong reaches the user.

## How

### One call per question
For each question the main API (Django) makes a single call to Bedrock's Converse interface: the
standing instructions (see [system prompt](persona/system-prompt.md)), the conversation's recent
exchanges and the new question go in, and one complete answer comes back. Converse takes the same
shape for every model Bedrock hosts, so changing models is changing which model is named in the
main API's configuration, plus the matching permission on the host's role. The answer is returned
whole rather than streamed. (inferred)

### Credentials
The main API reaches Bedrock with the EC2 host's own role in production and the developer's AWS
profile locally, through the AWS SDK's default credential lookup. No model key is stored anywhere.
The host's role may invoke only the configured model, through its cross-region inference profile,
so a change of model or region without a matching change to that permission makes every call fail.
(inferred)

### Timing
Each call has a connect and a read time limit, and the SDK may retry, with the whole budget
sized to finish before nginx gives up waiting on the main API. A slow answer therefore fails as
"advisor unavailable" rather than as a gateway timeout with no message. An answer that takes longer
than that to generate can't be returned without streaming (see the open question in the
[advisor README](README.md)). (inferred)

### Failures
Any error from Bedrock, an answer in an unexpected shape, or an empty answer is logged and reported
to the user as the advisor being unavailable right now. An answer cut off at the length limit is
still returned, and logged, because a truncated answer beats none. Nothing is saved for a failed
call, and its tokens are still counted if Bedrock reported them (see
[spend controls](spend-controls.md)). (inferred)

### What is recorded
Each saved exchange records which model answered and how many tokens it used, so answers from
different models can be compared later. (inferred)
