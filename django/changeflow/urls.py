from django.urls import path
from .views import TicketCreateView

urlpatterns = [
    path("api/tickets/", TicketCreateView.as_view(), name="tickets"),
]
