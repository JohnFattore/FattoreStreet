from rest_framework import serializers
from .models import Restaurant, Review, MenuItem, Favorite

class RestaurantSerializer(serializers.ModelSerializer):
    class Meta:
        model = Restaurant
        fields = [
                'yelp_id',
                'name',
                'address',
                'state',
                'city',
                'latitude',
                'longitude',
                'categories',
                'stars',
                'review_count',
                'id'
        ]

class ReviewSerializer(serializers.ModelSerializer):
    restaurant = serializers.PrimaryKeyRelatedField(queryset=Restaurant.objects.all())
    restaurant_detail = RestaurantSerializer(source='restaurant', read_only=True)
    rating = serializers.DecimalField(max_digits=2, decimal_places=1)

    class Meta:
        model = Review
        fields = [
                'user',
                'rating',
                'comment',
                'id',
                'restaurant',
                'restaurant_detail'
        ]
        # The owner always comes from the request (perform_create), never the
        # payload, so a review can't be created for or moved to another user.
        read_only_fields = ['user']

    def validate(self, data):
        user = self.context['request'].user
        # A PATCH may leave restaurant out; fall back to the review's own.
        restaurant = data.get('restaurant', getattr(self.instance, 'restaurant', None))

        existing = Review.objects.filter(user=user, restaurant=restaurant)
        if self.instance is not None:
            existing = existing.exclude(pk=self.instance.pk)
        if existing.exists():
            raise serializers.ValidationError("You have already reviewed this restaurant.")

        return data

class MenuItemSerializer(serializers.ModelSerializer):
    class Meta:
        model = MenuItem
        fields = [
                'restaurant',
                'name',
                'description',
                'price',
        ]

class FavoriteSerializer(serializers.ModelSerializer):
    class Meta:
        model = Favorite
        fields = [
                'menu_item',
                'user',
        ]