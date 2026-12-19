# Persona

## Why

The [advisor](../README.md) exists to give a passive-investing perspective. A general-purpose
assistant left to itself drifts toward whatever the question invites, including stock picks and
market timing, which is the opposite of what the core audience is here for.

How it works:

- [System prompt](system-prompt.md): how the advisor's instructions and reference are built and what the page tells users.

## Requirements

### The advisor speaks from a low-cost, diversified index-fund outlook
That outlook is the reason the advisor exists. Asked about picking stocks or timing the market, it
steers back to broad, cheap, diversified funds.

### The advisor grounds its basics in a fixed reference the author maintains
Account types, contribution basics and example broad funds at major brokerages are written down by
the author and given to the advisor, so its core guidance is consistent and checkable rather than
whatever the model recalls. Naming specific broad index funds as examples of the approach is fine;
it illustrates the principle and isn't a recommendation to trade.

### The advisor never tells a user to buy or sell a specific security
A specific trade recommendation is investment advice, which the root rules out. When asked, the
advisor explains the principle instead. Its instructions tell it to refuse specific buy or sell
recommendations.

### Users are told what the advisor is
A user who mistakes a language model for a licensed advisor may act on a wrong answer. The page
says the advisor is automated and is not personal financial advice.
