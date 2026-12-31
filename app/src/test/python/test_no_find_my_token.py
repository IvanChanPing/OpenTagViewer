"""
A sign-in that succeeds but leaves the app with nothing it can locate with.

Since 2026-10-12 Apple issues the Find My token (`searchPartyToken`) only to a sign-in
whose Anisette machine was minted by a Mac or an iPhone. A remote Anisette server still
completes the sign-in, so without the check in `sessionToStore` the app stores a session
that looks signed in and then fails every location fetch - issue #311.
"""

from __future__ import annotations

import pytest

from findmy.reports.state import LoginState

import main


class FakeAccount:
    """An account in a chosen state, carrying a chosen set of service tokens."""

    def __init__(self, tokens: dict | None, state: LoginState = LoginState.LOGGED_IN) -> None:
        self._tokens = tokens
        self.login_state = state
        self.closed = False

    @property
    def service_tokens(self):
        """Raises in the wrong login state, as FindMy.py's does."""
        if self._tokens is None:
            raise RuntimeError("tokens unavailable")
        return self._tokens

    def to_json(self) -> dict:
        return {"the": "session"}


@pytest.fixture(autouse=True)
def closing(monkeypatch):
    """`closeAccount` shuts down an HTTP session and a loop this account does not have."""
    def close(account) -> bool:
        account.closed = True
        return True

    monkeypatch.setattr(main, "closeAccount", close)


class TestASignInWithNoFindMyToken:
    @pytest.mark.parametrize("tokens", [
        pytest.param({"mmeAuthToken": "some-token"}, id="only the other token, as a server gets"),
        pytest.param({"searchPartyToken": ""}, id="an empty one"),
        pytest.param({}, id="none at all"),
        pytest.param(None, id="tokens that cannot be read"),
    ])
    def test_it_is_refused_and_nothing_is_handed_over_to_store(self, tokens):
        answer = main.sessionToStore(FakeAccount(tokens))

        assert answer["reason"] == main.REASON_NO_FIND_MY_TOKEN
        assert "session" not in answer

    def test_the_detail_names_what_is_missing(self):
        """The report page gets the token name, not just the reason code."""
        assert "searchPartyToken" in main.sessionToStore(FakeAccount({}))["error"]

    def test_the_account_is_closed(self):
        """Nothing uses it again, and its sockets are not released on their own."""
        account = FakeAccount({})

        main.sessionToStore(account)

        assert account.closed


class TestASignInWithTheToken:
    def test_the_session_is_the_exported_account(self):
        account = FakeAccount({"searchPartyToken": "the-token", "mmeAuthToken": "some-token"})

        assert main.sessionToStore(account) == {"session": main.exportToString(account)}
        assert not account.closed


def test_an_unfinished_sign_in_is_not_judged():
    """Its tokens cannot be read yet, which is not the same as Apple withholding one."""
    account = FakeAccount(None, state=LoginState.REQUIRE_2FA)

    assert "session" in main.sessionToStore(account)
    assert not account.closed
