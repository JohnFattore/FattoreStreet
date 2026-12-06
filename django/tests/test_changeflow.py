from django.urls import reverse
from rest_framework import status

from changeflow.models import ChangeRequest, Ticket
from tests.base import BaseAPITestCase


class ChangeRequestAPITests(BaseAPITestCase):
    """Change requests are the author's private queue, edited only in Django
    admin, so the API exposes no route for them at all."""

    def setUp(self):
        super().setUp()
        self.url = "/changeflow/api/requests/"
        self.change_request = ChangeRequest.objects.create(title="Request 1")
        self.detail_url = f"{self.url}{self.change_request.id}/"

    def test_list_and_create_are_not_routed(self):
        self.authenticate_client()
        self.assertEqual(self.client.get(self.url).status_code, status.HTTP_404_NOT_FOUND)
        response = self.client.post(self.url, {"title": "Fake"}, format="json")
        self.assertEqual(response.status_code, status.HTTP_404_NOT_FOUND)
        self.assertEqual(ChangeRequest.objects.count(), 1)

    def test_detail_update_and_delete_are_not_routed(self):
        self.authenticate_client()
        self.assertEqual(self.client.get(self.detail_url).status_code, status.HTTP_404_NOT_FOUND)
        response = self.client.patch(self.detail_url, {"title": "Changed"}, format="json")
        self.assertEqual(response.status_code, status.HTTP_404_NOT_FOUND)
        self.assertEqual(self.client.delete(self.detail_url).status_code, status.HTTP_404_NOT_FOUND)
        self.change_request.refresh_from_db()
        self.assertEqual(self.change_request.title, "Request 1")


class TicketCreateTests(BaseAPITestCase):
    def setUp(self):
        super().setUp()
        self.url = reverse("tickets")
        self.payload = {
            "title": "Profile page bug",
            "description": "The submit button is disabled after opening the modal twice.",
        }

    def test_authenticated_user_can_create_ticket(self):
        self.authenticate_client()
        response = self.client.post(self.url, self.payload, format="json")

        self.assertEqual(response.status_code, status.HTTP_201_CREATED)
        self.assertEqual(Ticket.objects.count(), 1)
        ticket = Ticket.objects.get()
        self.assertEqual(ticket.title, self.payload["title"])
        self.assertEqual(ticket.user, self.user)
        self.assertEqual(ticket.status, "OPEN")

    def test_unauthenticated_user_cannot_create_ticket(self):
        response = self.client.post(self.url, self.payload, format="json")
        self.assertEqual(response.status_code, status.HTTP_401_UNAUTHORIZED)


class UserDeactivationPolicyTests(BaseAPITestCase):
    def test_deactivated_user_cannot_obtain_jwt_token(self):
        self.user.is_active = False
        self.user.save(update_fields=["is_active"])

        response = self.client.post(
            reverse("token_obtain_pair"),
            {"username": "testuser", "password": "testpassword"},  # pragma: allowlist secret
            format="json",
        )

        self.assertEqual(response.status_code, status.HTTP_401_UNAUTHORIZED)
        self.assertIn("No active account found", str(response.data))

    def test_ticket_remains_after_user_deactivation(self):
        ticket = Ticket.objects.create(
            user=self.user,
            title="Feature request",
            description="Add export to CSV from account page.",
        )
        self.user.is_active = False
        self.user.save(update_fields=["is_active"])

        self.assertTrue(Ticket.objects.filter(id=ticket.id).exists())
        ticket.refresh_from_db()
        self.assertFalse(ticket.user.is_active)
