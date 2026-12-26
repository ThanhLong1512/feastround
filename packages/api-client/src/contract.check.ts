// Compile-time check of the generated client, run by "pnpm typecheck". It uses the fields a page needs the way a
// page would. When the spec renames, removes or retypes one of them, this file stops compiling, which is how the
// build notices a spec change the web code does not follow. Never imported at runtime.
import { getRestaurant, useGetRestaurant } from './generated/endpoints/restaurants/restaurants';
import type { Amenity, Cuisine, Restaurant } from './generated/model';

const cuisine: Cuisine = 'SNAILS';
const amenity: Amenity = 'SPORTS_SCREEN';

function summary(restaurant: Restaurant): string {
  const price = restaurant.priceRange
    ? `${restaurant.priceRange.min.amount}–${restaurant.priceRange.max.amount} ${restaurant.priceRange.min.currency}`
    : '';
  const firstPeriod = restaurant.openingHours[0];
  const hours = firstPeriod ? `${firstPeriod.dayOfWeek} ${firstPeriod.opens}–${firstPeriod.closes}` : '';
  const areas = restaurant.areas.map((area) => `${area.type}: ${area.name}`).join(', ');
  return [
    restaurant.id,
    restaurant.slug,
    restaurant.name,
    restaurant.address.line,
    restaurant.address.ward,
    restaurant.address.province,
    restaurant.cuisines.includes(cuisine) ? cuisine : '',
    restaurant.amenities.includes(amenity) ? amenity : '',
    price,
    hours,
    areas,
  ].join(' ');
}

export async function fetchSummary(id: string): Promise<string | undefined> {
  const response = await getRestaurant(id);
  return response.status === 200 ? summary(response.data) : undefined;
}

export function useRestaurantName(id: string): string | undefined {
  const query = useGetRestaurant(id);
  return query.data?.status === 200 ? query.data.data.name : undefined;
}
