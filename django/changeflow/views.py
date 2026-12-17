from rest_framework import permissions, generics
from .models import Ticket
from .serializers import TicketSerializer

# Change requests have no API: they are the author's private work queue,
# edited only in Django admin.

class TicketCreateView(generics.CreateAPIView):
    queryset = Ticket.objects.all()
    serializer_class = TicketSerializer
    permission_classes = [permissions.IsAuthenticated]

    def perform_create(self, serializer):
        serializer.save(user=self.request.user)
