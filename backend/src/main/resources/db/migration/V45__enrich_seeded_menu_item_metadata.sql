-- Author structured metadata and accent-normalised search text for the seeded catalog.
--
-- Ticket #19. Retrieval quality is bounded by chunk quality, and until now every seeded
-- menu item carried an empty metadata blob, so the chunk builder had no bilingual text,
-- ingredients, cuisine or tags to embed. This migration fills that gap for the V10 dishes,
-- the V12 smoke items and the V21 placeholder catalog.
--
-- Metadata shape mirrors com.foodya.backend.domain.value_objects.MenuItemMetadata, which
-- Jackson deserializes with its default (camelCase) property names. Values are dish facts
-- only: no price, rating, availability, open state or distance appears here or in
-- search_text -- those are volatile and belong in retrieval filters, never in an embedding.
--
-- Allergen rule: allergens is a POSITIVE list of what the dish contains. An empty list
-- never means safe. Items whose recipe is not authored (V21/V12 placeholders and any item
-- left untouched by the authored blocks below) carry the explicit "unknown" marker so the
-- hard allergen filter excludes them. The schema has no "none" value, so even a drink with
-- no known allergen still carries the marker rather than an empty list.
--
-- search_text is diacritic-stripped and lowercased at authoring time because neither H2
-- nor a portable SQL expression can unaccent Vietnamese text; the lexical adapter
-- normalises the query side the same way (V44 index expression applies unaccent again,
-- which is a no-op on already-normalised text).
--
-- Portability: plain UPDATE statements with literal values and correlated subqueries, so
-- the migration runs identically on PostgreSQL and on the H2 test profile. No JSONB
-- functions are used at migration time.

-- ---------------------------------------------------------------------------
-- V10 real dishes (Pho Vietnam Ha Noi, Pizza Paradise, Sushi Master)
-- ---------------------------------------------------------------------------
UPDATE menu_items
SET metadata = '{"nameVi":"Phở Tái","nameEn":"Rare Beef Pho","descriptionVi":"Phở bò tái truyền thống với thịt bò thái mỏng, nước dùng hầm xương bò thơm quế hồi, ăn kèm bánh phở và rau thơm.","descriptionEn":"Traditional pho with thinly sliced rare beef in aromatic beef bone broth, served with rice noodles and fresh herbs.","ingredients":["rice noodles","beef","beef bone broth","onion","ginger","star anise","cinnamon","fish sauce","scallion","cilantro"],"allergens":["fish","fish sauce"],"dietaryTags":["dairy-free","egg-free","high-protein"],"cuisineType":"vietnamese","mealTypes":["breakfast","lunch","dinner"],"spicyLevel":0,"servingSize":"1 bowl","seasonSuitability":["rainy","cold","cool"]}',
    search_text = 'pho tai rare beef pho pho bo tai truyen thong voi thit bo thai mong, nuoc dung ham xuong bo thom que hoi, an kem banh pho va rau thom. traditional pho with thinly sliced rare beef in aromatic beef bone broth, served with rice noodles and fresh herbs. rice noodles beef beef bone broth onion ginger star anise cinnamon fish sauce scallion cilantro vietnamese dairy-free egg-free high-protein'
WHERE id = 'c0c0c0c0-0001-0001-0001-c0c0c0c0c001';
UPDATE menu_items
SET metadata = '{"nameVi":"Phở Nạm","nameEn":"Beef Brisket Pho","descriptionVi":"Phở bò nạm với thịt bắp bò hầm nhừ, nước dùng thanh ngọt và bánh phở mềm.","descriptionEn":"Beef pho with tender slow-cooked brisket in a clear, lightly sweet broth.","ingredients":["rice noodles","beef brisket","beef bone broth","onion","ginger","star anise","fish sauce","scallion","cilantro"],"allergens":["fish","fish sauce"],"dietaryTags":["dairy-free","egg-free","high-protein"],"cuisineType":"vietnamese","mealTypes":["breakfast","lunch","dinner"],"spicyLevel":0,"servingSize":"1 bowl","seasonSuitability":["rainy","cold","cool"]}',
    search_text = 'pho nam beef brisket pho pho bo nam voi thit bap bo ham nhu, nuoc dung thanh ngot va banh pho mem. beef pho with tender slow-cooked brisket in a clear, lightly sweet broth. rice noodles beef brisket beef bone broth onion ginger star anise fish sauce scallion cilantro vietnamese dairy-free egg-free high-protein'
WHERE id = 'c0c0c0c0-0002-0002-0002-c0c0c0c0c002';
UPDATE menu_items
SET metadata = '{"nameVi":"Phở Gà","nameEn":"Chicken Pho","descriptionVi":"Phở gà ta với thịt ức gà xé, nước dùng gà trong và thơm gừng.","descriptionEn":"Fragrant chicken pho with shredded chicken breast in a clear ginger-scented chicken broth.","ingredients":["rice noodles","chicken","chicken broth","ginger","onion","fish sauce","scallion","cilantro"],"allergens":["fish","fish sauce"],"dietaryTags":["dairy-free","egg-free","high-protein"],"cuisineType":"vietnamese","mealTypes":["breakfast","lunch","dinner"],"spicyLevel":0,"servingSize":"1 bowl","seasonSuitability":["rainy","cold","cool"]}',
    search_text = 'pho ga chicken pho pho ga ta voi thit uc ga xe, nuoc dung ga trong va thom gung. fragrant chicken pho with shredded chicken breast in a clear ginger-scented chicken broth. rice noodles chicken chicken broth ginger onion fish sauce scallion cilantro vietnamese dairy-free egg-free high-protein'
WHERE id = 'c0c0c0c0-0003-0003-0003-c0c0c0c0c003';
UPDATE menu_items
SET metadata = '{"nameVi":"Bún Thang","nameEn":"Hanoi Chicken Vermicelli Soup","descriptionVi":"Bún thang Hà Nội với gà xé, trứng tráng thái sợi, giò lụa và mắm tôm.","descriptionEn":"Hanoi-style chicken vermicelli soup with shredded chicken, julienned omelette, pork sausage and shrimp paste.","ingredients":["rice vermicelli","chicken","egg","pork sausage","shrimp paste","fish sauce","scallion","cilantro"],"allergens":["egg","fish","fish sauce","shellfish","shrimp"],"dietaryTags":["dairy-free","high-protein"],"cuisineType":"vietnamese","mealTypes":["breakfast","lunch"],"spicyLevel":0,"servingSize":"1 bowl","seasonSuitability":["rainy","cold","cool"]}',
    search_text = 'bun thang hanoi chicken vermicelli soup bun thang ha noi voi ga xe, trung trang thai soi, gio lua va mam tom. hanoi-style chicken vermicelli soup with shredded chicken, julienned omelette, pork sausage and shrimp paste. rice vermicelli chicken egg pork sausage shrimp paste fish sauce scallion cilantro vietnamese dairy-free high-protein'
WHERE id = 'c0c0c0c0-0004-0004-0004-c0c0c0c0c004';
UPDATE menu_items
SET metadata = '{"nameVi":"Bún Bò Huế","nameEn":"Hue Spicy Beef Noodle Soup","descriptionVi":"Bún bò Huế cay nồng với nước dùng sả ớt, mắm ruốc, thịt bò và chả.","descriptionEn":"Hue-style spicy beef noodle soup with lemongrass chilli broth, shrimp paste, beef and pork sausage.","ingredients":["rice vermicelli","beef","pork sausage","lemongrass","chilli","shrimp paste","fish sauce","banana blossom"],"allergens":["fish","fish sauce","shellfish"],"dietaryTags":["dairy-free","high-protein"],"cuisineType":"vietnamese","mealTypes":["breakfast","lunch","dinner"],"spicyLevel":3,"servingSize":"1 bowl","seasonSuitability":["rainy","cold"]}',
    search_text = 'bun bo hue hue spicy beef noodle soup bun bo hue cay nong voi nuoc dung sa ot, mam ruoc, thit bo va cha. hue-style spicy beef noodle soup with lemongrass chilli broth, shrimp paste, beef and pork sausage. rice vermicelli beef pork sausage lemongrass chilli shrimp paste fish sauce banana blossom vietnamese dairy-free high-protein'
WHERE id = 'c0c0c0c0-0005-0005-0005-c0c0c0c0c005';
UPDATE menu_items
SET metadata = '{"nameVi":"Cơm Tấm Tài Sính","nameEn":"Broken Rice with Grilled Pork Chop","descriptionVi":"Cơm tấm sườn nướng, trứng ốp la, bì và nước mắm chua ngọt.","descriptionEn":"Fragrant broken rice with grilled pork chop, fried egg, shredded pork skin and sweet fish sauce dip.","ingredients":["broken rice","pork chop","egg","pork skin","fish sauce","pickled vegetables","scallion oil"],"allergens":["egg","fish","fish sauce"],"dietaryTags":["dairy-free","high-protein"],"cuisineType":"vietnamese","mealTypes":["breakfast","lunch"],"spicyLevel":0,"servingSize":"1 plate","seasonSuitability":["all-season"]}',
    search_text = 'com tam tai sinh broken rice with grilled pork chop com tam suon nuong, trung op la, bi va nuoc mam chua ngot. fragrant broken rice with grilled pork chop, fried egg, shredded pork skin and sweet fish sauce dip. broken rice pork chop egg pork skin fish sauce pickled vegetables scallion oil vietnamese dairy-free high-protein'
WHERE id = 'c0c0c0c0-0006-0006-0006-c0c0c0c0c006';
UPDATE menu_items
SET metadata = '{"nameVi":"Nước Mía Đá","nameEn":"Sugarcane Juice with Ice","descriptionVi":"Nước mía tươi ép tại quán, thêm tắc và đá mát lạnh.","descriptionEn":"Freshly pressed sugarcane juice with kumquat, served over ice.","ingredients":["sugarcane juice","kumquat","ice"],"allergens":["unknown"],"dietaryTags":["vegan","vegetarian","dairy-free","gluten-free"],"cuisineType":"vietnamese","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = 'nuoc mia da sugarcane juice with ice nuoc mia tuoi ep tai quan, them tac va da mat lanh. freshly pressed sugarcane juice with kumquat, served over ice. sugarcane juice kumquat ice vietnamese vegan vegetarian dairy-free gluten-free'
WHERE id = 'c0c0c0c0-0007-0007-0007-c0c0c0c0c007';
UPDATE menu_items
SET metadata = '{"nameVi":"Sữa Đậu Nành","nameEn":"Soy Milk","descriptionVi":"Sữa đậu nành nấu tại quán, dùng nóng hoặc lạnh.","descriptionEn":"House-made soy milk served warm or cold.","ingredients":["soybean","water","sugar"],"allergens":["soy"],"dietaryTags":["vegan","vegetarian","dairy-free","gluten-free"],"cuisineType":"vietnamese","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["all-season"]}',
    search_text = 'sua dau nanh soy milk sua dau nanh nau tai quan, dung nong hoac lanh. house-made soy milk served warm or cold. soybean water sugar vietnamese vegan vegetarian dairy-free gluten-free'
WHERE id = 'c0c0c0c0-0008-0008-0008-c0c0c0c0c008';
UPDATE menu_items
SET metadata = '{"nameVi":"Chè Ba Màu","nameEn":"Three-Colour Dessert","descriptionVi":"Chè ba màu gồm đậu xanh, đậu đỏ, thạch lá dứa, nước cốt dừa và đậu phộng rang.","descriptionEn":"Layered dessert of mung bean, red bean and pandan jelly in coconut milk with roasted peanuts.","ingredients":["mung bean","red bean","pandan jelly","coconut milk","tapioca","peanuts","sugar","ice"],"allergens":["peanut"],"dietaryTags":["vegetarian","dairy-free","gluten-free"],"cuisineType":"vietnamese","mealTypes":["snack","dessert"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = 'che ba mau three-colour dessert che ba mau gom dau xanh, dau do, thach la dua, nuoc cot dua va dau phong rang. layered dessert of mung bean, red bean and pandan jelly in coconut milk with roasted peanuts. mung bean red bean pandan jelly coconut milk tapioca peanuts sugar ice vietnamese vegetarian dairy-free gluten-free'
WHERE id = 'c0c0c0c0-0009-0009-0009-c0c0c0c0c009';
UPDATE menu_items
SET metadata = '{"nameVi":"Pizza Margarita Cao Cấp","nameEn":"Premium Margherita Pizza","descriptionVi":"Pizza Margherita với phô mai mozzarella tươi, sốt cà chua, húng quế và dầu ô liu.","descriptionEn":"Margherita pizza with fresh mozzarella, tomato sauce, basil and olive oil.","ingredients":["pizza dough","wheat flour","mozzarella","tomato sauce","basil","olive oil"],"allergens":["dairy","gluten"],"dietaryTags":["vegetarian"],"cuisineType":"italian","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 pizza (30 cm)","seasonSuitability":["all-season"]}',
    search_text = 'pizza margarita cao cap premium margherita pizza pizza margherita voi pho mai mozzarella tuoi, sot ca chua, hung que va dau o liu. margherita pizza with fresh mozzarella, tomato sauce, basil and olive oil. pizza dough wheat flour mozzarella tomato sauce basil olive oil italian vegetarian'
WHERE id = 'c0c0c0c0-0010-0010-0010-c0c0c0c0c010';
UPDATE menu_items
SET metadata = '{"nameVi":"Pizza Bọ Cày","nameEn":"Bacon Paradise Pizza","descriptionVi":"Pizza nhiều thịt với bacon, pepperoni, ham và phô mai.","descriptionEn":"Meat-heavy pizza with bacon, pepperoni, ham and extra cheese.","ingredients":["pizza dough","wheat flour","tomato sauce","mozzarella","bacon","pepperoni","ham"],"allergens":["dairy","gluten"],"dietaryTags":["high-protein"],"cuisineType":"italian","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 pizza (30 cm)","seasonSuitability":["all-season"]}',
    search_text = 'pizza bo cay bacon paradise pizza pizza nhieu thit voi bacon, pepperoni, ham va pho mai. meat-heavy pizza with bacon, pepperoni, ham and extra cheese. pizza dough wheat flour tomato sauce mozzarella bacon pepperoni ham italian high-protein'
WHERE id = 'c0c0c0c0-0011-0011-0011-c0c0c0c0c011';
UPDATE menu_items
SET metadata = '{"nameVi":"Pizza Gà BBQ","nameEn":"BBQ Chicken Pizza","descriptionVi":"Pizza gà nướng sốt BBQ với hành tây caramel và phô mai.","descriptionEn":"Pizza with tender chicken, caramelized onions, BBQ sauce and cheese.","ingredients":["pizza dough","wheat flour","chicken","bbq sauce","onion","mozzarella"],"allergens":["dairy","gluten"],"dietaryTags":["high-protein"],"cuisineType":"italian","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 pizza (30 cm)","seasonSuitability":["all-season"]}',
    search_text = 'pizza ga bbq bbq chicken pizza pizza ga nuong sot bbq voi hanh tay caramel va pho mai. pizza with tender chicken, caramelized onions, bbq sauce and cheese. pizza dough wheat flour chicken bbq sauce onion mozzarella italian high-protein'
WHERE id = 'c0c0c0c0-0012-0012-0012-c0c0c0c0c012';
UPDATE menu_items
SET metadata = '{"nameVi":"Pizza Không Phô Mai","nameEn":"No-Cheese Vegetable Pizza","descriptionVi":"Pizza đế cà chua với ớt chuông, nấm, hành tây và dầu ô liu, không phô mai.","descriptionEn":"Tomato-based pizza topped with bell pepper, mushroom, onion and olive oil, no cheese.","ingredients":["pizza dough","wheat flour","tomato sauce","bell pepper","mushroom","onion","olive oil"],"allergens":["gluten"],"dietaryTags":["vegetarian","dairy-free"],"cuisineType":"italian","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 pizza (30 cm)","seasonSuitability":["all-season"]}',
    search_text = 'pizza khong pho mai no-cheese vegetable pizza pizza de ca chua voi ot chuong, nam, hanh tay va dau o liu, khong pho mai. tomato-based pizza topped with bell pepper, mushroom, onion and olive oil, no cheese. pizza dough wheat flour tomato sauce bell pepper mushroom onion olive oil italian vegetarian dairy-free'
WHERE id = 'c0c0c0c0-0013-0013-0013-c0c0c0c0c013';
UPDATE menu_items
SET metadata = '{"nameVi":"Pizza Pepperoni","nameEn":"Pepperoni Pizza","descriptionVi":"Pizza pepperoni cổ điển với phô mai mozzarella.","descriptionEn":"Classic pepperoni pizza with mozzarella cheese.","ingredients":["pizza dough","wheat flour","tomato sauce","mozzarella","pepperoni"],"allergens":["dairy","gluten"],"dietaryTags":["high-protein"],"cuisineType":"italian","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 pizza (30 cm)","seasonSuitability":["all-season"]}',
    search_text = 'pizza pepperoni pepperoni pizza pizza pepperoni co dien voi pho mai mozzarella. classic pepperoni pizza with mozzarella cheese. pizza dough wheat flour tomato sauce mozzarella pepperoni italian high-protein'
WHERE id = 'c0c0c0c0-0014-0014-0014-c0c0c0c0c014';
UPDATE menu_items
SET metadata = '{"nameVi":"Salad Caesar","nameEn":"Caesar Salad","descriptionVi":"Xà lách romaine giòn với phô mai parmesan, bánh mì nướng và sốt Caesar.","descriptionEn":"Crisp romaine lettuce with parmesan, croutons and Caesar dressing.","ingredients":["romaine lettuce","parmesan","croutons","wheat bread","caesar dressing","egg","anchovy","garlic"],"allergens":["dairy","egg","fish","gluten"],"dietaryTags":[],"cuisineType":"italian","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 bowl","seasonSuitability":["hot","sunny"]}',
    search_text = 'salad caesar caesar salad xa lach romaine gion voi pho mai parmesan, banh mi nuong va sot caesar. crisp romaine lettuce with parmesan, croutons and caesar dressing. romaine lettuce parmesan croutons wheat bread caesar dressing egg anchovy garlic italian '
WHERE id = 'c0c0c0c0-0015-0015-0015-c0c0c0c0c015';
UPDATE menu_items
SET metadata = '{"nameVi":"Bánh Mì Bơ Tỏi","nameEn":"Garlic Bread with Mozzarella","descriptionVi":"Bánh mì nướng giòn phết bơ tỏi và phô mai mozzarella.","descriptionEn":"Crispy baked bread with garlic butter and melted mozzarella.","ingredients":["bread","wheat flour","butter","garlic","mozzarella","parsley"],"allergens":["dairy","gluten"],"dietaryTags":["vegetarian"],"cuisineType":"italian","mealTypes":["snack","dinner"],"spicyLevel":0,"servingSize":"4 pieces","seasonSuitability":["all-season"]}',
    search_text = 'banh mi bo toi garlic bread with mozzarella banh mi nuong gion phet bo toi va pho mai mozzarella. crispy baked bread with garlic butter and melted mozzarella. bread wheat flour butter garlic mozzarella parsley italian vegetarian'
WHERE id = 'c0c0c0c0-0016-0016-0016-c0c0c0c0c016';
UPDATE menu_items
SET metadata = '{"nameVi":"Cơm Cuộn California","nameEn":"California Roll","descriptionVi":"Cơm cuộn California với thịt cua, bơ, dưa leo và mè rang.","descriptionEn":"California roll with crab, avocado, cucumber and toasted sesame seeds.","ingredients":["sushi rice","nori","crab","avocado","cucumber","sesame seeds","mayonnaise"],"allergens":["crab","egg","sesame","shellfish"],"dietaryTags":["high-protein"],"cuisineType":"japanese","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"8 pieces","seasonSuitability":["all-season"]}',
    search_text = 'com cuon california california roll com cuon california voi thit cua, bo, dua leo va me rang. california roll with crab, avocado, cucumber and toasted sesame seeds. sushi rice nori crab avocado cucumber sesame seeds mayonnaise japanese high-protein'
WHERE id = 'c0c0c0c0-0017-0017-0017-c0c0c0c0c017';
UPDATE menu_items
SET metadata = '{"nameVi":"Cơm Cuộn Cá Ngừ Béo (Toro)","nameEn":"Toro Fatty Tuna Roll","descriptionVi":"Cơm cuộn cá ngừ béo với sốt mayonnaise cay và mè rang.","descriptionEn":"Premium fatty tuna roll with spicy mayonnaise and sesame seeds.","ingredients":["sushi rice","nori","fatty tuna","spicy mayonnaise","scallion","sesame seeds"],"allergens":["egg","fish","sesame"],"dietaryTags":["high-protein"],"cuisineType":"japanese","mealTypes":["lunch","dinner"],"spicyLevel":2,"servingSize":"8 pieces","seasonSuitability":["all-season"]}',
    search_text = 'com cuon ca ngu beo (toro) toro fatty tuna roll com cuon ca ngu beo voi sot mayonnaise cay va me rang. premium fatty tuna roll with spicy mayonnaise and sesame seeds. sushi rice nori fatty tuna spicy mayonnaise scallion sesame seeds japanese high-protein'
WHERE id = 'c0c0c0c0-0018-0018-0018-c0c0c0c0c018';
UPDATE menu_items
SET metadata = '{"nameVi":"Cơm Cuộn Cá Hồi Cay","nameEn":"Spicy Salmon Roll","descriptionVi":"Cơm cuộn cá hồi tươi với sốt mayonnaise cay và tương ớt sriracha.","descriptionEn":"Fresh salmon roll with spicy mayonnaise and sriracha.","ingredients":["sushi rice","nori","salmon","spicy mayonnaise","sriracha","scallion","sesame seeds"],"allergens":["egg","fish","sesame"],"dietaryTags":["high-protein"],"cuisineType":"japanese","mealTypes":["lunch","dinner"],"spicyLevel":2,"servingSize":"8 pieces","seasonSuitability":["all-season"]}',
    search_text = 'com cuon ca hoi cay spicy salmon roll com cuon ca hoi tuoi voi sot mayonnaise cay va tuong ot sriracha. fresh salmon roll with spicy mayonnaise and sriracha. sushi rice nori salmon spicy mayonnaise sriracha scallion sesame seeds japanese high-protein'
WHERE id = 'c0c0c0c0-0019-0019-0019-c0c0c0c0c019';
UPDATE menu_items
SET metadata = '{"nameVi":"Sashimi Tổng Hợp","nameEn":"Assorted Sashimi Platter","descriptionVi":"Sashimi tổng hợp gồm cá ngừ, cá hồi, cá thu và cá tráp, 10 miếng.","descriptionEn":"Assorted sashimi of tuna, salmon, mackerel and sea bream, 10 pieces.","ingredients":["tuna","salmon","mackerel","sea bream","daikon","shiso","wasabi","soy sauce"],"allergens":["fish","gluten","soy"],"dietaryTags":["high-protein","low-calorie"],"cuisineType":"japanese","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"10 pieces","seasonSuitability":["all-season"]}',
    search_text = 'sashimi tong hop assorted sashimi platter sashimi tong hop gom ca ngu, ca hoi, ca thu va ca trap, 10 mieng. assorted sashimi of tuna, salmon, mackerel and sea bream, 10 pieces. tuna salmon mackerel sea bream daikon shiso wasabi soy sauce japanese high-protein low-calorie'
WHERE id = 'c0c0c0c0-0020-0020-0020-c0c0c0c0c020';
UPDATE menu_items
SET metadata = '{"nameVi":"Sashimi Cao Cấp","nameEn":"Premium Sashimi Combo","descriptionVi":"Sashimi thượng hạng do bếp trưởng chọn lọc, 15 miếng.","descriptionEn":"Chef''s selection of premium sashimi cuts, 15 pieces.","ingredients":["assorted sashimi cuts","raw fish","daikon","shiso","wasabi","soy sauce"],"allergens":["fish","gluten","soy"],"dietaryTags":["high-protein"],"cuisineType":"japanese","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"15 pieces","seasonSuitability":["all-season"]}',
    search_text = 'sashimi cao cap premium sashimi combo sashimi thuong hang do bep truong chon loc, 15 mieng. chef''s selection of premium sashimi cuts, 15 pieces. assorted sashimi cuts raw fish daikon shiso wasabi soy sauce japanese high-protein'
WHERE id = 'c0c0c0c0-0021-0021-0021-c0c0c0c0c021';
UPDATE menu_items
SET metadata = '{"nameVi":"Súp Miso","nameEn":"Miso Soup","descriptionVi":"Súp miso truyền thống với tương đậu nành lên men, đậu hũ và rong biển.","descriptionEn":"Traditional miso soup with fermented soybean paste, tofu and seaweed.","ingredients":["miso paste","soybean","tofu","wakame","dashi","scallion"],"allergens":["fish","soy"],"dietaryTags":["low-calorie"],"cuisineType":"japanese","mealTypes":["breakfast","lunch","dinner"],"spicyLevel":0,"servingSize":"1 bowl","seasonSuitability":["rainy","cold","cool"]}',
    search_text = 'sup miso miso soup sup miso truyen thong voi tuong dau nanh len men, dau hu va rong bien. traditional miso soup with fermented soybean paste, tofu and seaweed. miso paste soybean tofu wakame dashi scallion japanese low-calorie'
WHERE id = 'c0c0c0c0-0022-0022-0022-c0c0c0c0c022';
UPDATE menu_items
SET metadata = '{"nameVi":"Đậu Nành Hấp (Edamame)","nameEn":"Edamame","descriptionVi":"Đậu nành non hấp với muối, món khai vị nhẹ.","descriptionEn":"Steamed soybean pods lightly seasoned with salt.","ingredients":["edamame","soybean","salt"],"allergens":["soy"],"dietaryTags":["vegan","vegetarian","gluten-free","dairy-free","high-protein"],"cuisineType":"japanese","mealTypes":["snack"],"spicyLevel":0,"servingSize":"1 bowl","seasonSuitability":["all-season"]}',
    search_text = 'dau nanh hap (edamame) edamame dau nanh non hap voi muoi, mon khai vi nhe. steamed soybean pods lightly seasoned with salt. edamame soybean salt japanese vegan vegetarian gluten-free dairy-free high-protein'
WHERE id = 'c0c0c0c0-0023-0023-0023-c0c0c0c0c023';
UPDATE menu_items
SET metadata = '{"nameVi":"Mì Đặc Trưng","nameEn":"Seed Noodles","descriptionVi":"Món mì đặc trưng của quán, công thức theo mùa.","descriptionEn":"House noodle dish, recipe varies by season.","ingredients":["house recipe","seasonal ingredients"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"fusion","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 bowl","seasonSuitability":["all-season"]}',
    search_text = 'mi dac trung seed noodles mon mi dac trung cua quan, cong thuc theo mua. house noodle dish, recipe varies by season. house recipe seasonal ingredients fusion '
WHERE id = '18181818-1818-1818-1818-181818181818';
UPDATE menu_items
SET metadata = '{"nameVi":"Súp Đặc Trưng","nameEn":"Seed Soup","descriptionVi":"Món súp đặc trưng của quán, công thức theo mùa.","descriptionEn":"House soup, recipe varies by season.","ingredients":["house recipe","seasonal ingredients"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"fusion","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 bowl","seasonSuitability":["rainy","cold"]}',
    search_text = 'sup dac trung seed soup mon sup dac trung cua quan, cong thuc theo mua. house soup, recipe varies by season. house recipe seasonal ingredients fusion '
WHERE id = '19191919-1919-1919-1919-191919191919';

-- ---------------------------------------------------------------------------
-- V21 placeholder catalog: one profile per (restaurant cuisine, item role).
-- Descriptions are cuisine-level and the recipe is not authored, so allergens stay
-- unknown. search_text is composed from the (ASCII) seed name plus a static suffix.
-- ---------------------------------------------------------------------------
UPDATE menu_items
SET metadata = '{"nameVi":"Bữa Chính Đặc Trưng","nameEn":"Signature Main Meal","descriptionVi":"Món chính đặc trưng của quán theo phong cách Việt Nam, công thức của bếp trưởng.","descriptionEn":"House signature main dish in Vietnamese style, prepared to the chef''s recipe.","ingredients":["house recipe","seasonal ingredients","herbs"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"vietnamese","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 set","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon chinh dac trung cua quan theo phong cach viet nam, cong thuc cua bep truong. house signature main dish in vietnamese style, prepared to the chef''s recipe. house recipe seasonal ingredients herbs vietnamese lunch dinner'
WHERE name LIKE 'Seed Signature Meal %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'vietnamese');
UPDATE menu_items
SET metadata = '{"nameVi":"Món Phụ Đặc Trưng","nameEn":"Signature Side Dish","descriptionVi":"Món phụ đặc trưng của quán theo phong cách Việt Nam.","descriptionEn":"House side dish in Vietnamese style.","ingredients":["house recipe","seasonal vegetables"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"vietnamese","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 portion","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon phu dac trung cua quan theo phong cach viet nam. house side dish in vietnamese style. house recipe seasonal vegetables vietnamese lunch dinner'
WHERE name LIKE 'Seed Side Dish %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'vietnamese');
UPDATE menu_items
SET metadata = '{"nameVi":"Đồ Uống Đặc Trưng","nameEn":"Signature Drink","descriptionVi":"Đồ uống đặc trưng của quán theo phong cách Việt Nam.","descriptionEn":"House drink in Vietnamese style.","ingredients":["house beverage","ice"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"vietnamese","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = lower(name) || ' do uong dac trung cua quan theo phong cach viet nam. house drink in vietnamese style. house beverage ice vietnamese breakfast snack'
WHERE name LIKE 'Seed Drink %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'vietnamese');
UPDATE menu_items
SET metadata = '{"nameVi":"Bữa Chính Đặc Trưng","nameEn":"Signature Main Meal","descriptionVi":"Món chính đặc trưng của quán theo phong cách Thái Lan, công thức của bếp trưởng.","descriptionEn":"House signature main dish in Thai style, prepared to the chef''s recipe.","ingredients":["house recipe","seasonal ingredients","herbs"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"thai","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 set","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon chinh dac trung cua quan theo phong cach thai lan, cong thuc cua bep truong. house signature main dish in thai style, prepared to the chef''s recipe. house recipe seasonal ingredients herbs thai lunch dinner'
WHERE name LIKE 'Seed Signature Meal %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'thai');
UPDATE menu_items
SET metadata = '{"nameVi":"Món Phụ Đặc Trưng","nameEn":"Signature Side Dish","descriptionVi":"Món phụ đặc trưng của quán theo phong cách Thái Lan.","descriptionEn":"House side dish in Thai style.","ingredients":["house recipe","seasonal vegetables"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"thai","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 portion","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon phu dac trung cua quan theo phong cach thai lan. house side dish in thai style. house recipe seasonal vegetables thai lunch dinner'
WHERE name LIKE 'Seed Side Dish %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'thai');
UPDATE menu_items
SET metadata = '{"nameVi":"Đồ Uống Đặc Trưng","nameEn":"Signature Drink","descriptionVi":"Đồ uống đặc trưng của quán theo phong cách Thái Lan.","descriptionEn":"House drink in Thai style.","ingredients":["house beverage","ice"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"thai","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = lower(name) || ' do uong dac trung cua quan theo phong cach thai lan. house drink in thai style. house beverage ice thai breakfast snack'
WHERE name LIKE 'Seed Drink %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'thai');
UPDATE menu_items
SET metadata = '{"nameVi":"Bữa Chính Đặc Trưng","nameEn":"Signature Main Meal","descriptionVi":"Món chính đặc trưng của quán theo phong cách Hàn Quốc, công thức của bếp trưởng.","descriptionEn":"House signature main dish in Korean style, prepared to the chef''s recipe.","ingredients":["house recipe","seasonal ingredients","herbs"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"korean","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 set","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon chinh dac trung cua quan theo phong cach han quoc, cong thuc cua bep truong. house signature main dish in korean style, prepared to the chef''s recipe. house recipe seasonal ingredients herbs korean lunch dinner'
WHERE name LIKE 'Seed Signature Meal %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'korean');
UPDATE menu_items
SET metadata = '{"nameVi":"Món Phụ Đặc Trưng","nameEn":"Signature Side Dish","descriptionVi":"Món phụ đặc trưng của quán theo phong cách Hàn Quốc.","descriptionEn":"House side dish in Korean style.","ingredients":["house recipe","seasonal vegetables"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"korean","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 portion","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon phu dac trung cua quan theo phong cach han quoc. house side dish in korean style. house recipe seasonal vegetables korean lunch dinner'
WHERE name LIKE 'Seed Side Dish %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'korean');
UPDATE menu_items
SET metadata = '{"nameVi":"Đồ Uống Đặc Trưng","nameEn":"Signature Drink","descriptionVi":"Đồ uống đặc trưng của quán theo phong cách Hàn Quốc.","descriptionEn":"House drink in Korean style.","ingredients":["house beverage","ice"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"korean","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = lower(name) || ' do uong dac trung cua quan theo phong cach han quoc. house drink in korean style. house beverage ice korean breakfast snack'
WHERE name LIKE 'Seed Drink %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'korean');
UPDATE menu_items
SET metadata = '{"nameVi":"Bữa Chính Đặc Trưng","nameEn":"Signature Main Meal","descriptionVi":"Món chính đặc trưng của quán theo phong cách Nhật Bản, công thức của bếp trưởng.","descriptionEn":"House signature main dish in Japanese style, prepared to the chef''s recipe.","ingredients":["house recipe","seasonal ingredients","herbs"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"japanese","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 set","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon chinh dac trung cua quan theo phong cach nhat ban, cong thuc cua bep truong. house signature main dish in japanese style, prepared to the chef''s recipe. house recipe seasonal ingredients herbs japanese lunch dinner'
WHERE name LIKE 'Seed Signature Meal %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'japanese');
UPDATE menu_items
SET metadata = '{"nameVi":"Món Phụ Đặc Trưng","nameEn":"Signature Side Dish","descriptionVi":"Món phụ đặc trưng của quán theo phong cách Nhật Bản.","descriptionEn":"House side dish in Japanese style.","ingredients":["house recipe","seasonal vegetables"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"japanese","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 portion","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon phu dac trung cua quan theo phong cach nhat ban. house side dish in japanese style. house recipe seasonal vegetables japanese lunch dinner'
WHERE name LIKE 'Seed Side Dish %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'japanese');
UPDATE menu_items
SET metadata = '{"nameVi":"Đồ Uống Đặc Trưng","nameEn":"Signature Drink","descriptionVi":"Đồ uống đặc trưng của quán theo phong cách Nhật Bản.","descriptionEn":"House drink in Japanese style.","ingredients":["house beverage","ice"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"japanese","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = lower(name) || ' do uong dac trung cua quan theo phong cach nhat ban. house drink in japanese style. house beverage ice japanese breakfast snack'
WHERE name LIKE 'Seed Drink %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'japanese');
UPDATE menu_items
SET metadata = '{"nameVi":"Bữa Chính Đặc Trưng","nameEn":"Signature Main Meal","descriptionVi":"Món chính đặc trưng của quán theo phong cách Ý, công thức của bếp trưởng.","descriptionEn":"House signature main dish in Italian style, prepared to the chef''s recipe.","ingredients":["house recipe","seasonal ingredients","herbs"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"italian","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 set","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon chinh dac trung cua quan theo phong cach y, cong thuc cua bep truong. house signature main dish in italian style, prepared to the chef''s recipe. house recipe seasonal ingredients herbs italian lunch dinner'
WHERE name LIKE 'Seed Signature Meal %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'italian');
UPDATE menu_items
SET metadata = '{"nameVi":"Món Phụ Đặc Trưng","nameEn":"Signature Side Dish","descriptionVi":"Món phụ đặc trưng của quán theo phong cách Ý.","descriptionEn":"House side dish in Italian style.","ingredients":["house recipe","seasonal vegetables"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"italian","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 portion","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon phu dac trung cua quan theo phong cach y. house side dish in italian style. house recipe seasonal vegetables italian lunch dinner'
WHERE name LIKE 'Seed Side Dish %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'italian');
UPDATE menu_items
SET metadata = '{"nameVi":"Đồ Uống Đặc Trưng","nameEn":"Signature Drink","descriptionVi":"Đồ uống đặc trưng của quán theo phong cách Ý.","descriptionEn":"House drink in Italian style.","ingredients":["house beverage","ice"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"italian","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = lower(name) || ' do uong dac trung cua quan theo phong cach y. house drink in italian style. house beverage ice italian breakfast snack'
WHERE name LIKE 'Seed Drink %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'italian');
UPDATE menu_items
SET metadata = '{"nameVi":"Bữa Chính Đặc Trưng","nameEn":"Signature Main Meal","descriptionVi":"Món chính đặc trưng của quán theo phong cách Trung Hoa, công thức của bếp trưởng.","descriptionEn":"House signature main dish in Chinese style, prepared to the chef''s recipe.","ingredients":["house recipe","seasonal ingredients","herbs"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"chinese","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 set","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon chinh dac trung cua quan theo phong cach trung hoa, cong thuc cua bep truong. house signature main dish in chinese style, prepared to the chef''s recipe. house recipe seasonal ingredients herbs chinese lunch dinner'
WHERE name LIKE 'Seed Signature Meal %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'chinese');
UPDATE menu_items
SET metadata = '{"nameVi":"Món Phụ Đặc Trưng","nameEn":"Signature Side Dish","descriptionVi":"Món phụ đặc trưng của quán theo phong cách Trung Hoa.","descriptionEn":"House side dish in Chinese style.","ingredients":["house recipe","seasonal vegetables"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"chinese","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 portion","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon phu dac trung cua quan theo phong cach trung hoa. house side dish in chinese style. house recipe seasonal vegetables chinese lunch dinner'
WHERE name LIKE 'Seed Side Dish %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'chinese');
UPDATE menu_items
SET metadata = '{"nameVi":"Đồ Uống Đặc Trưng","nameEn":"Signature Drink","descriptionVi":"Đồ uống đặc trưng của quán theo phong cách Trung Hoa.","descriptionEn":"House drink in Chinese style.","ingredients":["house beverage","ice"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"chinese","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = lower(name) || ' do uong dac trung cua quan theo phong cach trung hoa. house drink in chinese style. house beverage ice chinese breakfast snack'
WHERE name LIKE 'Seed Drink %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'chinese');
UPDATE menu_items
SET metadata = '{"nameVi":"Bữa Chính Đặc Trưng","nameEn":"Signature Main Meal","descriptionVi":"Món chính đặc trưng của quán theo phong cách Ấn Độ, công thức của bếp trưởng.","descriptionEn":"House signature main dish in Indian style, prepared to the chef''s recipe.","ingredients":["house recipe","seasonal ingredients","herbs"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"indian","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 set","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon chinh dac trung cua quan theo phong cach an do, cong thuc cua bep truong. house signature main dish in indian style, prepared to the chef''s recipe. house recipe seasonal ingredients herbs indian lunch dinner'
WHERE name LIKE 'Seed Signature Meal %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'indian');
UPDATE menu_items
SET metadata = '{"nameVi":"Món Phụ Đặc Trưng","nameEn":"Signature Side Dish","descriptionVi":"Món phụ đặc trưng của quán theo phong cách Ấn Độ.","descriptionEn":"House side dish in Indian style.","ingredients":["house recipe","seasonal vegetables"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"indian","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 portion","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon phu dac trung cua quan theo phong cach an do. house side dish in indian style. house recipe seasonal vegetables indian lunch dinner'
WHERE name LIKE 'Seed Side Dish %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'indian');
UPDATE menu_items
SET metadata = '{"nameVi":"Đồ Uống Đặc Trưng","nameEn":"Signature Drink","descriptionVi":"Đồ uống đặc trưng của quán theo phong cách Ấn Độ.","descriptionEn":"House drink in Indian style.","ingredients":["house beverage","ice"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"indian","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = lower(name) || ' do uong dac trung cua quan theo phong cach an do. house drink in indian style. house beverage ice indian breakfast snack'
WHERE name LIKE 'Seed Drink %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'indian');
UPDATE menu_items
SET metadata = '{"nameVi":"Bữa Chính Đặc Trưng","nameEn":"Signature Main Meal","descriptionVi":"Món chính đặc trưng của quán theo phong cách burger Mỹ, công thức của bếp trưởng.","descriptionEn":"House signature main dish in American burger style, prepared to the chef''s recipe.","ingredients":["house recipe","seasonal ingredients","herbs"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"burgers","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 set","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon chinh dac trung cua quan theo phong cach burger my, cong thuc cua bep truong. house signature main dish in american burger style, prepared to the chef''s recipe. house recipe seasonal ingredients herbs burgers lunch dinner'
WHERE name LIKE 'Seed Signature Meal %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'burgers');
UPDATE menu_items
SET metadata = '{"nameVi":"Món Phụ Đặc Trưng","nameEn":"Signature Side Dish","descriptionVi":"Món phụ đặc trưng của quán theo phong cách burger Mỹ.","descriptionEn":"House side dish in American burger style.","ingredients":["house recipe","seasonal vegetables"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"burgers","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 portion","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon phu dac trung cua quan theo phong cach burger my. house side dish in american burger style. house recipe seasonal vegetables burgers lunch dinner'
WHERE name LIKE 'Seed Side Dish %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'burgers');
UPDATE menu_items
SET metadata = '{"nameVi":"Đồ Uống Đặc Trưng","nameEn":"Signature Drink","descriptionVi":"Đồ uống đặc trưng của quán theo phong cách burger Mỹ.","descriptionEn":"House drink in American burger style.","ingredients":["house beverage","ice"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"burgers","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = lower(name) || ' do uong dac trung cua quan theo phong cach burger my. house drink in american burger style. house beverage ice burgers breakfast snack'
WHERE name LIKE 'Seed Drink %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'burgers');
UPDATE menu_items
SET metadata = '{"nameVi":"Bữa Chính Đặc Trưng","nameEn":"Signature Main Meal","descriptionVi":"Món chính đặc trưng của quán theo phong cách lành mạnh, công thức của bếp trưởng.","descriptionEn":"House signature main dish in healthy style, prepared to the chef''s recipe.","ingredients":["house recipe","seasonal ingredients","herbs"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"healthy","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 set","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon chinh dac trung cua quan theo phong cach lanh manh, cong thuc cua bep truong. house signature main dish in healthy style, prepared to the chef''s recipe. house recipe seasonal ingredients herbs healthy lunch dinner'
WHERE name LIKE 'Seed Signature Meal %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'healthy');
UPDATE menu_items
SET metadata = '{"nameVi":"Món Phụ Đặc Trưng","nameEn":"Signature Side Dish","descriptionVi":"Món phụ đặc trưng của quán theo phong cách lành mạnh.","descriptionEn":"House side dish in healthy style.","ingredients":["house recipe","seasonal vegetables"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"healthy","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 portion","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon phu dac trung cua quan theo phong cach lanh manh. house side dish in healthy style. house recipe seasonal vegetables healthy lunch dinner'
WHERE name LIKE 'Seed Side Dish %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'healthy');
UPDATE menu_items
SET metadata = '{"nameVi":"Đồ Uống Đặc Trưng","nameEn":"Signature Drink","descriptionVi":"Đồ uống đặc trưng của quán theo phong cách lành mạnh.","descriptionEn":"House drink in healthy style.","ingredients":["house beverage","ice"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"healthy","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = lower(name) || ' do uong dac trung cua quan theo phong cach lanh manh. house drink in healthy style. house beverage ice healthy breakfast snack'
WHERE name LIKE 'Seed Drink %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'healthy');
UPDATE menu_items
SET metadata = '{"nameVi":"Bữa Chính Đặc Trưng","nameEn":"Signature Main Meal","descriptionVi":"Món chính đặc trưng của quán theo phong cách tráng miệng, công thức của bếp trưởng.","descriptionEn":"House signature main dish in dessert style, prepared to the chef''s recipe.","ingredients":["house recipe","seasonal ingredients","herbs"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"desserts","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 set","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon chinh dac trung cua quan theo phong cach trang mieng, cong thuc cua bep truong. house signature main dish in dessert style, prepared to the chef''s recipe. house recipe seasonal ingredients herbs desserts lunch dinner'
WHERE name LIKE 'Seed Signature Meal %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'desserts');
UPDATE menu_items
SET metadata = '{"nameVi":"Món Phụ Đặc Trưng","nameEn":"Signature Side Dish","descriptionVi":"Món phụ đặc trưng của quán theo phong cách tráng miệng.","descriptionEn":"House side dish in dessert style.","ingredients":["house recipe","seasonal vegetables"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"desserts","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 portion","seasonSuitability":["all-season"]}',
    search_text = lower(name) || ' mon phu dac trung cua quan theo phong cach trang mieng. house side dish in dessert style. house recipe seasonal vegetables desserts lunch dinner'
WHERE name LIKE 'Seed Side Dish %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'desserts');
UPDATE menu_items
SET metadata = '{"nameVi":"Đồ Uống Đặc Trưng","nameEn":"Signature Drink","descriptionVi":"Đồ uống đặc trưng của quán theo phong cách tráng miệng.","descriptionEn":"House drink in dessert style.","ingredients":["house beverage","ice"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"desserts","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = lower(name) || ' do uong dac trung cua quan theo phong cach trang mieng. house drink in dessert style. house beverage ice desserts breakfast snack'
WHERE name LIKE 'Seed Drink %'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'desserts');

-- ---------------------------------------------------------------------------
-- Safety net: any menu item still without authored metadata (the crawl-generated V22
-- catalogs) gets the conservative placeholder. Ingredients and cuisine are deliberately
-- omitted rather than invented: the chunk still carries the item name, its description
-- and the restaurant identity/cuisine, and the allergen filter stays conservative.
-- ---------------------------------------------------------------------------
UPDATE menu_items
SET metadata = '{"nameVi":"","nameEn":"","descriptionVi":"","descriptionEn":"","ingredients":["house recipe"],"allergens":["unknown"],"dietaryTags":[],"cuisineType":"","mealTypes":[],"spicyLevel":0,"servingSize":"1 person","seasonSuitability":[]}',
    search_text = lower(coalesce(name, '') || ' ' || coalesce(description, ''))
WHERE metadata IS NULL OR metadata = '' OR metadata = '{}';
