-- Replace the generic nearby-test catalog with cuisine-specific restaurant and menu data.
-- V20/V21 are kept immutable because they may already be applied in deployed databases.

UPDATE restaurants
SET name = CASE CAST(id AS VARCHAR)
        WHEN '20000001-0001-0001-0001-000000000001' THEN 'Phở Bò Gia Truyền Đông Hòa'
        WHEN '20000002-0002-0002-0002-000000000002' THEN 'Bếp Thái Chiang Mai'
        WHEN '20000003-0003-0003-0003-000000000003' THEN 'Seoul Garden BBQ'
        WHEN '20000004-0004-0004-0004-000000000004' THEN 'Sushi Koi Thu Đức'
        WHEN '20000005-0005-0005-0005-000000000005' THEN 'Napoli Pizza & Pasta'
        WHEN '20000006-0006-0006-0006-000000000006' THEN 'Dim Sum Hồng Kông'
        WHEN '20000007-0007-0007-0007-000000000007' THEN 'Delhi Spice House'
        WHEN '20000008-0008-0008-0008-000000000008' THEN 'Burger Station Linh Xuân'
        WHEN '20000009-0009-0009-0009-000000000009' THEN 'Bếp Xanh Thu Đức'
        WHEN '2000000a-000a-000a-000a-00000000000a' THEN 'Tiệm Chè Ngọt Lành'
        WHEN '2000000b-000b-000b-000b-00000000000b' THEN 'Phở Nhà Mình'
        WHEN '2000000c-000c-000c-000c-00000000000c' THEN 'Món Thái Sả Ớt'
        WHEN '2000000d-000d-000d-000d-00000000000d' THEN 'Gogi House Hàn Quốc'
        WHEN '2000000e-000e-000e-000e-00000000000e' THEN 'Sakura Sushi & Ramen'
        WHEN '2000000f-000f-000f-000f-00000000000f' THEN 'Trattoria Bella'
        WHEN '20000010-0010-0010-0010-000000000010' THEN 'Vịt Quay Phúc Ký'
        WHEN '20000011-0011-0011-0011-000000000011' THEN 'Namaste Ấn Độ'
        WHEN '20000012-0012-0012-0012-000000000012' THEN 'Burger 79'
        WHEN '20000013-0013-0013-0013-000000000013' THEN 'Rau Lành Kitchen'
        WHEN '20000014-0014-0014-0014-000000000014' THEN 'Chè Mây'
        WHEN '20000015-0015-0015-0015-000000000015' THEN 'Bún Phở Hương Quê'
        WHEN '20000016-0016-0016-0016-000000000016' THEN 'Thai Orchid Kitchen'
        WHEN '20000017-0017-0017-0017-000000000017' THEN 'Seoul Table'
        WHEN '20000018-0018-0018-0018-000000000018' THEN 'Tokyo Bento'
        WHEN '20000019-0019-0019-0019-000000000019' THEN 'Pasta Corner'
        WHEN '2000001a-001a-001a-001a-00000000001a' THEN 'Quảng Đông Gia'
        WHEN '2000001b-001b-001b-001b-00000000001b' THEN 'Tandoori Palace'
        WHEN '2000001c-001c-001c-001c-00000000001c' THEN 'Smash Burger Thu Đức'
        WHEN '2000001d-001d-001d-001d-00000000001d' THEN 'Grain & Greens'
        WHEN '2000001e-001e-001e-001e-00000000001e' THEN 'Chè Ba Miền'
        WHEN '2000001f-001f-001f-001f-00000000001f' THEN 'Phở Bếp Mẹ'
        WHEN '20000020-0020-0020-0020-000000000020' THEN 'Bangkok Bistro'
        WHEN '20000021-0021-0021-0021-000000000021' THEN 'Gà Nướng Han Cook'
        WHEN '20000022-0022-0022-0022-000000000022' THEN 'Nhật Bản Mộc'
        WHEN '20000023-0023-0023-0023-000000000023' THEN 'Osteria Sài Gòn'
        WHEN '20000024-0024-0024-0024-000000000024' THEN 'Mì Kéo Thượng Hải'
        WHEN '20000025-0025-0025-0025-000000000025' THEN 'Curry Leaf'
        WHEN '20000026-0026-0026-0026-000000000026' THEN 'Bò Kẹp Nhà Làm'
        WHEN '20000027-0027-0027-0027-000000000027' THEN 'Eat Clean Bistro'
        WHEN '20000028-0028-0028-0028-000000000028' THEN 'Góc Tráng Miệng'
        WHEN '20000029-0029-0029-0029-000000000029' THEN 'Quán Việt Mộc Mạc'
        WHEN '2000002a-002a-002a-002a-00000000002a' THEN 'Siam Garden'
        WHEN '2000002b-002b-002b-002b-00000000002b' THEN 'Kimchi House'
        WHEN '2000002c-002c-002c-002c-00000000002c' THEN 'Bếp Nhật Hikari'
        WHEN '2000002d-002d-002d-002d-00000000002d' THEN 'Pizza Roma Thu Đức'
        WHEN '2000002e-002e-002e-002e-00000000002e' THEN 'Hương Vị Hoa'
        WHEN '2000002f-002f-002f-002f-00000000002f' THEN 'Masala Corner'
        WHEN '20000030-0030-0030-0030-000000000030' THEN 'Grill & Bun'
        WHEN '20000031-0031-0031-0031-000000000031' THEN 'Fresh Bowl'
        WHEN '20000032-0032-0032-0032-000000000032' THEN 'Tiệm Ngọt Sài Gòn'
        ELSE name
    END,
    description = CASE lower(cuisine_type)
        WHEN 'vietnamese' THEN 'Quán ăn Việt tại khu vực Đông Hòa, phục vụ phở bò, gỏi cuốn và các món quen thuộc của bữa cơm Việt.'
        WHEN 'thai' THEN 'Ẩm thực Thái với món xào me, gỏi đu đủ và trà Thái pha cùng sữa.'
        WHEN 'korean' THEN 'Quán ăn Hàn Quốc phục vụ cơm trộn, canh kim chi và món gà sốt gochujang.'
        WHEN 'japanese' THEN 'Quán Nhật phục vụ sushi cá hồi, edamame và matcha latte.'
        WHEN 'italian' THEN 'Ẩm thực Ý với pizza phô mai, bruschetta cà chua và cà phê espresso.'
        WHEN 'chinese' THEN 'Quán Hoa phục vụ há cảo tôm, cơm chiên Dương Châu và sữa đậu nành.'
        WHEN 'indian' THEN 'Ẩm thực Ấn Độ với cà ri gà bơ, samosa rau củ và mango lassi.'
        WHEN 'burgers' THEN 'Quán burger phục vụ burger bò phô mai, khoai tây chiên và milkshake chocolate.'
        WHEN 'healthy' THEN 'Bếp ăn lành mạnh với tô quinoa gà nướng, salad bơ óc chó và sinh tố chuối sữa chua.'
        WHEN 'desserts' THEN 'Tiệm tráng miệng phục vụ chè ba màu, bánh flan và chè Thái.'
        ELSE description
    END,
    updated_at = CURRENT_TIMESTAMP
WHERE CAST(id AS VARCHAR) LIKE '200000%';

-- Each cuisine's three menu entries now describe an actual dish/drink rather than a
-- position-based placeholder. Metadata contains stable recipe context only; price,
-- availability, rating and distance remain outside the embedding text.
UPDATE menu_items
SET name = 'Phở Bò Tái',
    description = 'Bánh phở mềm, thịt bò tái thái mỏng và nước dùng hầm xương bò thơm quế hồi, ăn kèm rau thơm.',
    metadata = '{"nameVi":"Phở Bò Tái","nameEn":"Rare Beef Pho","descriptionVi":"Bánh phở mềm, thịt bò tái thái mỏng và nước dùng hầm xương bò thơm quế hồi, ăn kèm rau thơm.","descriptionEn":"Rice noodles with thinly sliced rare beef in aromatic beef-bone broth, served with fresh herbs.","ingredients":["rice noodles","beef","beef bone broth","onion","ginger","star anise","fish sauce","scallion","cilantro"],"allergens":["fish","fish sauce"],"dietaryTags":["dairy-free","high-protein"],"cuisineType":"vietnamese","mealTypes":["breakfast","lunch"],"spicyLevel":0,"servingSize":"1 bowl","seasonSuitability":["rainy","cold","cool"]}',
    search_text = 'pho bo tai rare beef pho banh pho mem, thit bo tai thai mong va nuoc dung ham xuong bo thom que hoi, an kem rau thom. rice noodles with thinly sliced rare beef in aromatic beef-bone broth, served with fresh herbs. rice noodles beef beef bone broth onion ginger star anise fish sauce scallion cilantro vietnamese dairy-free high-protein'
WHERE CAST(id AS VARCHAR) LIKE '330000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'vietnamese');

UPDATE menu_items
SET name = 'Pad Thái Tôm',
    description = 'Hủ tiếu gạo xào me với tôm, trứng, giá, đậu phộng rang và nước mắm.',
    metadata = '{"nameVi":"Pad Thái Tôm","nameEn":"Shrimp Pad Thai","descriptionVi":"Hủ tiếu gạo xào me với tôm, trứng, giá, đậu phộng rang và nước mắm.","descriptionEn":"Stir-fried rice noodles with shrimp, egg, bean sprouts, tamarind and roasted peanuts.","ingredients":["rice noodles","shrimp","egg","bean sprouts","tamarind","peanuts","fish sauce","scallion"],"allergens":["shellfish","egg","peanut","fish"],"dietaryTags":[],"cuisineType":"thai","mealTypes":["lunch","dinner"],"spicyLevel":1,"servingSize":"1 plate","seasonSuitability":["hot","rainy"]}',
    search_text = 'pad thai tom shrimp pad thai hu tieu gao xao me voi tom, trung, gia, dau phong rang va nuoc mam. stir-fried rice noodles with shrimp, egg, bean sprouts, tamarind and roasted peanuts. rice noodles shrimp egg bean sprouts tamarind peanuts fish sauce scallion thai lunch dinner spicy'
WHERE CAST(id AS VARCHAR) LIKE '330000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'thai');

UPDATE menu_items
SET name = 'Bibimbap Bò',
    description = 'Cơm trộn Hàn Quốc với thịt bò xào, rau củ theo mùa, trứng ốp la và sốt gochujang.',
    metadata = '{"nameVi":"Bibimbap Bò","nameEn":"Beef Bibimbap","descriptionVi":"Cơm trộn Hàn Quốc với thịt bò xào, rau củ theo mùa, trứng ốp la và sốt gochujang.","descriptionEn":"Korean rice bowl with stir-fried beef, seasonal vegetables, a fried egg and gochujang sauce.","ingredients":["rice","beef","egg","spinach","carrot","bean sprouts","sesame oil","soy sauce","gochujang"],"allergens":["egg","soy","sesame"],"dietaryTags":["high-protein"],"cuisineType":"korean","mealTypes":["lunch","dinner"],"spicyLevel":1,"servingSize":"1 bowl","seasonSuitability":["all-season"]}',
    search_text = 'bibimbap bo beef bibimbap com tron han quoc voi thit bo xao, rau cu theo mua, trung op la va sot gochujang. korean rice bowl with stir-fried beef, seasonal vegetables, a fried egg and gochujang sauce. rice beef egg spinach carrot bean sprouts sesame oil soy sauce gochujang korean high-protein lunch dinner spicy'
WHERE CAST(id AS VARCHAR) LIKE '330000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'korean');

UPDATE menu_items
SET name = 'Sushi Cá Hồi',
    description = 'Nigiri sushi gồm cơm giấm Nhật và lát cá hồi tươi, dùng kèm gừng ngâm và nước tương.',
    metadata = '{"nameVi":"Sushi Cá Hồi","nameEn":"Salmon Nigiri Sushi","descriptionVi":"Nigiri sushi gồm cơm giấm Nhật và lát cá hồi tươi, dùng kèm gừng ngâm và nước tương.","descriptionEn":"Japanese vinegared rice topped with fresh salmon, served with pickled ginger and soy sauce.","ingredients":["salmon","sushi rice","rice vinegar","soy sauce","pickled ginger","wasabi"],"allergens":["fish","soy","wheat"],"dietaryTags":["dairy-free"],"cuisineType":"japanese","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"6 pieces","seasonSuitability":["hot","all-season"]}',
    search_text = 'sushi ca hoi salmon nigiri sushi nigiri sushi gom com giam nhat va lat ca hoi tuoi, dung kem gung ngam va nuoc tuong. japanese vinegared rice topped with fresh salmon, served with pickled ginger and soy sauce. salmon sushi rice rice vinegar soy sauce pickled ginger wasabi fish wheat japanese dairy-free lunch dinner'
WHERE CAST(id AS VARCHAR) LIKE '330000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'japanese');

UPDATE menu_items
SET name = 'Pizza Margherita',
    description = 'Đế bánh mì Ý nướng với sốt cà chua, phô mai mozzarella và lá húng quế tươi.',
    metadata = '{"nameVi":"Pizza Margherita","nameEn":"Margherita Pizza","descriptionVi":"Đế bánh mì Ý nướng với sốt cà chua, phô mai mozzarella và lá húng quế tươi.","descriptionEn":"Italian pizza topped with tomato sauce, mozzarella cheese and fresh basil.","ingredients":["wheat flour","tomato","mozzarella","basil","olive oil","yeast"],"allergens":["gluten","dairy"],"dietaryTags":["vegetarian"],"cuisineType":"italian","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 pizza","seasonSuitability":["all-season"]}',
    search_text = 'pizza margherita margherita pizza de banh mi y nuong voi sot ca chua, pho mai mozzarella va la hung que tuoi. italian pizza topped with tomato sauce, mozzarella cheese and fresh basil. wheat flour tomato mozzarella basil olive oil yeast gluten dairy vegetarian italian lunch dinner'
WHERE CAST(id AS VARCHAR) LIKE '330000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'italian');

UPDATE menu_items
SET name = 'Há Cảo Tôm',
    description = 'Há cảo vỏ bột mì hấp, nhân tôm băm và măng, dùng nóng với nước tương.',
    metadata = '{"nameVi":"Há Cảo Tôm","nameEn":"Steamed Shrimp Dumplings","descriptionVi":"Há cảo vỏ bột mì hấp, nhân tôm băm và măng, dùng nóng với nước tương.","descriptionEn":"Steamed wheat dumplings filled with chopped shrimp and bamboo shoots, served with soy sauce.","ingredients":["wheat flour","shrimp","bamboo shoots","sesame oil","soy sauce"],"allergens":["gluten","shellfish","soy","sesame"],"dietaryTags":[],"cuisineType":"chinese","mealTypes":["breakfast","lunch","snack"],"spicyLevel":0,"servingSize":"4 pieces","seasonSuitability":["all-season"]}',
    search_text = 'ha cao tom steamed shrimp dumplings ha cao vo bot mi hap, nhan tom bam va mang, dung nong voi nuoc tuong. steamed wheat dumplings filled with chopped shrimp and bamboo shoots, served with soy sauce. wheat flour shrimp bamboo shoots sesame oil soy sauce gluten shellfish chinese breakfast lunch snack'
WHERE CAST(id AS VARCHAR) LIKE '330000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'chinese');

UPDATE menu_items
SET name = 'Cà Ri Gà Bơ',
    description = 'Cà ri gà kiểu Bắc Ấn nấu với cà chua, bơ, kem sữa chua và gia vị garam masala.',
    metadata = '{"nameVi":"Cà Ri Gà Bơ","nameEn":"North Indian Butter Chicken","descriptionVi":"Cà ri gà kiểu Bắc Ấn nấu với cà chua, bơ, kem sữa chua và gia vị garam masala.","descriptionEn":"North Indian chicken curry simmered with tomato, butter, yogurt, cream and garam masala.","ingredients":["chicken","tomato","butter","cream","yogurt","garam masala","ginger","garlic"],"allergens":["dairy"],"dietaryTags":["high-protein","gluten-free"],"cuisineType":"indian","mealTypes":["lunch","dinner"],"spicyLevel":1,"servingSize":"1 bowl","seasonSuitability":["rainy","cold"]}',
    search_text = 'ca ri ga bo north indian butter chicken ca ri ga kieu bac an nau voi ca chua, bo, kem sua chua va gia vi garam masala. north indian chicken curry simmered with tomato, butter, yogurt, cream and garam masala. chicken tomato butter cream yogurt garam masala ginger garlic dairy high-protein gluten-free indian lunch dinner'
WHERE CAST(id AS VARCHAR) LIKE '330000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'indian');

UPDATE menu_items
SET name = 'Burger Bò Phô Mai',
    description = 'Burger bò áp chảo với phô mai cheddar, rau xà lách, cà chua và sốt mayonnaise trong bánh mì mè.',
    metadata = '{"nameVi":"Burger Bò Phô Mai","nameEn":"Cheeseburger","descriptionVi":"Burger bò áp chảo với phô mai cheddar, rau xà lách, cà chua và sốt mayonnaise trong bánh mì mè.","descriptionEn":"Seared beef patty with cheddar, lettuce, tomato and mayonnaise in a sesame bun.","ingredients":["beef","wheat bun","cheddar","lettuce","tomato","mayonnaise","egg","sesame"],"allergens":["gluten","dairy","egg","sesame"],"dietaryTags":["high-protein"],"cuisineType":"burgers","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 burger","seasonSuitability":["all-season"]}',
    search_text = 'burger bo pho mai cheeseburger burger bo ap chao voi pho mai cheddar, rau xa lach, ca chua va sot mayonnaise trong banh mi me. seared beef patty with cheddar, lettuce, tomato and mayonnaise in a sesame bun. beef wheat bun cheddar lettuce tomato mayonnaise egg sesame gluten dairy high-protein burgers lunch dinner'
WHERE CAST(id AS VARCHAR) LIKE '330000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'burgers');

UPDATE menu_items
SET name = 'Tô Quinoa Gà Nướng',
    description = 'Tô quinoa với ức gà nướng, bông cải xanh, dưa leo và sốt tahini mè rang.',
    metadata = '{"nameVi":"Tô Quinoa Gà Nướng","nameEn":"Grilled Chicken Quinoa Bowl","descriptionVi":"Tô quinoa với ức gà nướng, bông cải xanh, dưa leo và sốt tahini mè rang.","descriptionEn":"Quinoa bowl with grilled chicken breast, broccoli, cucumber and roasted-sesame tahini dressing.","ingredients":["quinoa","chicken breast","broccoli","cucumber","tahini","lemon","olive oil"],"allergens":["sesame"],"dietaryTags":["gluten-free","high-protein"],"cuisineType":"healthy","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 bowl","seasonSuitability":["hot","all-season"]}',
    search_text = 'to quinoa ga nuong grilled chicken quinoa bowl to quinoa voi uc ga nuong, bong cai xanh, dua leo va sot tahini me rang. quinoa bowl with grilled chicken breast, broccoli, cucumber and roasted-sesame tahini dressing. quinoa chicken breast broccoli cucumber tahini lemon olive oil sesame gluten-free high-protein healthy lunch dinner'
WHERE CAST(id AS VARCHAR) LIKE '330000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'healthy');

UPDATE menu_items
SET name = 'Chè Ba Màu',
    description = 'Chè lạnh gồm đậu xanh, đậu đỏ, thạch lá dứa và nước cốt dừa.',
    metadata = '{"nameVi":"Chè Ba Màu","nameEn":"Three-Color Vietnamese Dessert","descriptionVi":"Chè lạnh gồm đậu xanh, đậu đỏ, thạch lá dứa và nước cốt dừa.","descriptionEn":"Chilled Vietnamese layered dessert with mung beans, red beans, pandan jelly and coconut milk.","ingredients":["mung beans","red beans","pandan jelly","coconut milk","sugar","crushed ice"],"allergens":["unknown"],"dietaryTags":["vegan","vegetarian","dairy-free"],"cuisineType":"desserts","mealTypes":["snack","dessert"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = 'che ba mau three-color vietnamese dessert che lanh gom dau xanh, dau do, thach la dua va nuoc cot dua. chilled vietnamese layered dessert with mung beans, red beans, pandan jelly and coconut milk. mung beans red beans pandan jelly coconut milk sugar crushed ice vegan vegetarian dairy-free desserts snack dessert'
WHERE CAST(id AS VARCHAR) LIKE '330000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'desserts');

UPDATE menu_items
SET name = 'Gỏi Cuốn Tôm Thịt',
    description = 'Bánh tráng cuốn tôm, thịt heo, bún tươi và rau sống, ăn kèm tương đậu phộng.',
    metadata = '{"nameVi":"Gỏi Cuốn Tôm Thịt","nameEn":"Shrimp and Pork Fresh Spring Rolls","descriptionVi":"Bánh tráng cuốn tôm, thịt heo, bún tươi và rau sống, ăn kèm tương đậu phộng.","descriptionEn":"Fresh rice-paper rolls filled with shrimp, pork, rice vermicelli and herbs, served with peanut dipping sauce.","ingredients":["rice paper","shrimp","pork","rice vermicelli","lettuce","mint","peanut sauce","hoisin sauce"],"allergens":["shellfish","peanut","soy"],"dietaryTags":["dairy-free"],"cuisineType":"vietnamese","mealTypes":["lunch","snack"],"spicyLevel":0,"servingSize":"4 rolls","seasonSuitability":["hot","all-season"]}',
    search_text = 'goi cuon tom thit shrimp and pork fresh spring rolls banh trang cuon tom, thit heo, bun tuoi va rau song, an kem tuong dau phong. fresh rice-paper rolls filled with shrimp, pork, rice vermicelli and herbs, served with peanut dipping sauce. rice paper shrimp pork rice vermicelli lettuce mint peanut sauce hoisin sauce shellfish peanut soy vietnamese dairy-free lunch snack'
WHERE CAST(id AS VARCHAR) LIKE '340000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'vietnamese');

UPDATE menu_items
SET name = 'Gỏi Đu Đủ Thái',
    description = 'Đu đủ xanh bào trộn cà chua, đậu que, nước cốt chanh, nước mắm và đậu phộng.',
    metadata = '{"nameVi":"Gỏi Đu Đủ Thái","nameEn":"Thai Green Papaya Salad","descriptionVi":"Đu đủ xanh bào trộn cà chua, đậu que, nước cốt chanh, nước mắm và đậu phộng.","descriptionEn":"Shredded green papaya tossed with tomato, green beans, lime, fish sauce and peanuts.","ingredients":["green papaya","tomato","green beans","lime","fish sauce","peanuts","garlic","chili"],"allergens":["fish","peanut"],"dietaryTags":["dairy-free"],"cuisineType":"thai","mealTypes":["lunch","dinner"],"spicyLevel":2,"servingSize":"1 plate","seasonSuitability":["hot"]}',
    search_text = 'goi du du thai thai green papaya salad du du xanh bao tron ca chua, dau que, nuoc cot chanh, nuoc mam va dau phong. shredded green papaya tossed with tomato, green beans, lime, fish sauce and peanuts. green papaya tomato green beans lime fish sauce peanuts garlic chili fish dairy-free thai lunch dinner spicy'
WHERE CAST(id AS VARCHAR) LIKE '340000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'thai');

UPDATE menu_items
SET name = 'Canh Kim Chi Thịt Heo',
    description = 'Canh kim chi nấu với thịt heo, đậu hũ non, hành lá và nước dùng cá cơm cay.',
    metadata = '{"nameVi":"Canh Kim Chi Thịt Heo","nameEn":"Pork Kimchi Jjigae","descriptionVi":"Canh kim chi nấu với thịt heo, đậu hũ non, hành lá và nước dùng cá cơm cay.","descriptionEn":"Spicy Korean stew of kimchi, pork and soft tofu in anchovy broth, finished with scallions.","ingredients":["kimchi","pork","soft tofu","anchovy broth","gochugaru","scallion","garlic"],"allergens":["soy","fish"],"dietaryTags":["dairy-free","high-protein"],"cuisineType":"korean","mealTypes":["lunch","dinner"],"spicyLevel":2,"servingSize":"1 pot","seasonSuitability":["rainy","cold","cool"]}',
    search_text = 'canh kim chi thit heo pork kimchi jjigae canh kim chi nau voi thit heo, dau hu non, hanh la va nuoc dung ca com cay. spicy korean stew of kimchi, pork and soft tofu in anchovy broth, finished with scallions. kimchi pork soft tofu anchovy broth gochugaru scallion garlic soy fish dairy-free high-protein korean lunch dinner spicy'
WHERE CAST(id AS VARCHAR) LIKE '340000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'korean');

UPDATE menu_items
SET name = 'Edamame Muối',
    description = 'Đậu nành Nhật luộc chín, rắc muối biển và dùng nóng.',
    metadata = '{"nameVi":"Edamame Muối","nameEn":"Salted Edamame","descriptionVi":"Đậu nành Nhật luộc chín, rắc muối biển và dùng nóng.","descriptionEn":"Japanese soybeans steamed until tender and lightly seasoned with sea salt.","ingredients":["edamame","sea salt"],"allergens":["soy"],"dietaryTags":["vegan","vegetarian","gluten-free","dairy-free"],"cuisineType":"japanese","mealTypes":["snack","appetizer"],"spicyLevel":0,"servingSize":"1 bowl","seasonSuitability":["all-season"]}',
    search_text = 'edamame muoi salted edamame dau nanh nhat luoc chin, rac muoi bien va dung nong. japanese soybeans steamed until tender and lightly seasoned with sea salt. edamame sea salt soy vegan vegetarian gluten-free dairy-free japanese snack appetizer'
WHERE CAST(id AS VARCHAR) LIKE '340000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'japanese');

UPDATE menu_items
SET name = 'Bruschetta Cà Chua',
    description = 'Bánh mì baguette nướng giòn phủ cà chua tươi, tỏi, dầu ô liu và húng quế.',
    metadata = '{"nameVi":"Bruschetta Cà Chua","nameEn":"Tomato Bruschetta","descriptionVi":"Bánh mì baguette nướng giòn phủ cà chua tươi, tỏi, dầu ô liu và húng quế.","descriptionEn":"Toasted baguette topped with fresh tomato, garlic, olive oil and basil.","ingredients":["wheat baguette","tomato","garlic","olive oil","basil"],"allergens":["gluten"],"dietaryTags":["vegan","vegetarian","dairy-free"],"cuisineType":"italian","mealTypes":["snack","appetizer"],"spicyLevel":0,"servingSize":"4 slices","seasonSuitability":["hot","all-season"]}',
    search_text = 'bruschetta ca chua tomato bruschetta banh mi baguette nuong gion phu ca chua tuoi, toi, dau o liu va hung que. toasted baguette topped with fresh tomato, garlic, olive oil and basil. wheat baguette tomato garlic olive oil basil gluten vegan vegetarian dairy-free italian snack appetizer'
WHERE CAST(id AS VARCHAR) LIKE '340000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'italian');

UPDATE menu_items
SET name = 'Cơm Chiên Dương Châu',
    description = 'Cơm chiên với trứng, tôm, thịt heo, đậu Hà Lan và nước tương.',
    metadata = '{"nameVi":"Cơm Chiên Dương Châu","nameEn":"Yangzhou Fried Rice","descriptionVi":"Cơm chiên với trứng, tôm, thịt heo, đậu Hà Lan và nước tương.","descriptionEn":"Chinese fried rice with egg, shrimp, pork, peas and soy sauce.","ingredients":["rice","egg","shrimp","pork","peas","carrot","soy sauce","scallion"],"allergens":["egg","shellfish","soy","wheat"],"dietaryTags":["high-protein"],"cuisineType":"chinese","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 bowl","seasonSuitability":["all-season"]}',
    search_text = 'com chien duong chau yangzhou fried rice com chien voi trung, tom, thit heo, dau ha lan va nuoc tuong. chinese fried rice with egg, shrimp, pork, peas and soy sauce. rice egg shrimp pork peas carrot soy sauce scallion shellfish wheat high-protein chinese lunch dinner'
WHERE CAST(id AS VARCHAR) LIKE '340000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'chinese');

UPDATE menu_items
SET name = 'Samosa Rau Củ',
    description = 'Bánh gối chiên giòn nhân khoai tây, đậu Hà Lan và gia vị masala.',
    metadata = '{"nameVi":"Samosa Rau Củ","nameEn":"Vegetable Samosa","descriptionVi":"Bánh gối chiên giòn nhân khoai tây, đậu Hà Lan và gia vị masala.","descriptionEn":"Crisp pastry filled with potato, peas and fragrant masala spices.","ingredients":["wheat flour","potato","peas","onion","cumin","coriander","vegetable oil"],"allergens":["gluten"],"dietaryTags":["vegan","vegetarian","dairy-free"],"cuisineType":"indian","mealTypes":["snack","appetizer"],"spicyLevel":1,"servingSize":"2 pieces","seasonSuitability":["rainy","cool"]}',
    search_text = 'samosa rau cu vegetable samosa banh goi chien gion nhan khoai tay, dau ha lan va gia vi masala. crisp pastry filled with potato, peas and fragrant masala spices. wheat flour potato peas onion cumin coriander vegetable oil gluten vegan vegetarian dairy-free indian snack appetizer spicy'
WHERE CAST(id AS VARCHAR) LIKE '340000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'indian');

UPDATE menu_items
SET name = 'Khoai Tây Chiên',
    description = 'Khoai tây cắt que chiên giòn với dầu thực vật, dùng kèm tương cà.',
    metadata = '{"nameVi":"Khoai Tây Chiên","nameEn":"French Fries","descriptionVi":"Khoai tây cắt que chiên giòn với dầu thực vật, dùng kèm tương cà.","descriptionEn":"Crispy potato fries cooked in vegetable oil and served with tomato ketchup.","ingredients":["potato","vegetable oil","salt","tomato ketchup"],"allergens":["unknown"],"dietaryTags":["vegan","vegetarian","gluten-free","dairy-free"],"cuisineType":"burgers","mealTypes":["snack","side"],"spicyLevel":0,"servingSize":"1 portion","seasonSuitability":["all-season"]}',
    search_text = 'khoai tay chien french fries khoai tay cat que chien gion voi dau thuc vat, dung kem tuong ca. crispy potato fries cooked in vegetable oil and served with tomato ketchup. potato vegetable oil salt tomato ketchup vegan vegetarian gluten-free dairy-free burgers snack side'
WHERE CAST(id AS VARCHAR) LIKE '340000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'burgers');

UPDATE menu_items
SET name = 'Salad Bơ Óc Chó',
    description = 'Salad bơ, rau xà lách, cà chua bi và óc chó trộn dầu ô liu cùng nước cốt chanh.',
    metadata = '{"nameVi":"Salad Bơ Óc Chó","nameEn":"Avocado and Walnut Salad","descriptionVi":"Salad bơ, rau xà lách, cà chua bi và óc chó trộn dầu ô liu cùng nước cốt chanh.","descriptionEn":"Avocado, lettuce, cherry tomato and walnut salad dressed with olive oil and lemon.","ingredients":["avocado","lettuce","cherry tomato","walnut","olive oil","lemon"],"allergens":["tree nut"],"dietaryTags":["vegan","vegetarian","gluten-free","dairy-free"],"cuisineType":"healthy","mealTypes":["lunch","dinner"],"spicyLevel":0,"servingSize":"1 bowl","seasonSuitability":["hot","all-season"]}',
    search_text = 'salad bo oc cho avocado and walnut salad salad bo, rau xa lach, ca chua bi va oc cho tron dau o liu cung nuoc cot chanh. avocado, lettuce, cherry tomato and walnut salad dressed with olive oil and lemon. avocado lettuce cherry tomato walnut olive oil lemon tree nut vegan vegetarian gluten-free dairy-free healthy lunch dinner'
WHERE CAST(id AS VARCHAR) LIKE '340000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'healthy');

UPDATE menu_items
SET name = 'Bánh Flan Caramel',
    description = 'Bánh trứng hấp mềm từ trứng và sữa, phủ lớp caramel nấu vàng.',
    metadata = '{"nameVi":"Bánh Flan Caramel","nameEn":"Caramel Custard Flan","descriptionVi":"Bánh trứng hấp mềm từ trứng và sữa, phủ lớp caramel nấu vàng.","descriptionEn":"Silky steamed egg-and-milk custard topped with golden caramel.","ingredients":["egg","whole milk","sugar","vanilla"],"allergens":["egg","dairy"],"dietaryTags":["vegetarian","gluten-free"],"cuisineType":"desserts","mealTypes":["snack","dessert"],"spicyLevel":0,"servingSize":"1 cup","seasonSuitability":["hot","all-season"]}',
    search_text = 'banh flan caramel caramel custard flan banh trung hap mem tu trung va sua, phu lop caramel nau vang. silky steamed egg-and-milk custard topped with golden caramel. egg whole milk sugar vanilla egg dairy vegetarian gluten-free desserts snack dessert'
WHERE CAST(id AS VARCHAR) LIKE '340000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'desserts');

UPDATE menu_items
SET name = 'Cà Phê Sữa Đá',
    description = 'Cà phê phin đậm vị pha cùng sữa đặc và đá viên.',
    metadata = '{"nameVi":"Cà Phê Sữa Đá","nameEn":"Vietnamese Iced Coffee with Condensed Milk","descriptionVi":"Cà phê phin đậm vị pha cùng sữa đặc và đá viên.","descriptionEn":"Strong Vietnamese phin coffee sweetened with condensed milk and poured over ice.","ingredients":["ground coffee","condensed milk","ice"],"allergens":["dairy"],"dietaryTags":["vegetarian","gluten-free"],"cuisineType":"vietnamese","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = 'ca phe sua da vietnamese iced coffee with condensed milk ca phe phin dam vi pha cung sua dac va da vien. strong vietnamese phin coffee sweetened with condensed milk and poured over ice. ground coffee condensed milk ice dairy vegetarian gluten-free vietnamese breakfast snack'
WHERE CAST(id AS VARCHAR) LIKE '350000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'vietnamese');

UPDATE menu_items
SET name = 'Trà Thái Sữa',
    description = 'Trà đen Thái Lan pha cùng sữa đặc, sữa bay hơi và đá viên.',
    metadata = '{"nameVi":"Trà Thái Sữa","nameEn":"Thai Iced Milk Tea","descriptionVi":"Trà đen Thái Lan pha cùng sữa đặc, sữa bay hơi và đá viên.","descriptionEn":"Strong Thai black tea mixed with condensed and evaporated milk, served over ice.","ingredients":["black tea","condensed milk","evaporated milk","ice"],"allergens":["dairy"],"dietaryTags":["vegetarian","gluten-free"],"cuisineType":"thai","mealTypes":["lunch","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = 'tra thai sua thai iced milk tea tra den thai lan pha cung sua dac, sua bay hoi va da vien. strong thai black tea mixed with condensed and evaporated milk, served over ice. black tea condensed milk evaporated milk dairy vegetarian gluten-free thai lunch snack'
WHERE CAST(id AS VARCHAR) LIKE '350000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'thai');

UPDATE menu_items
SET name = 'Nước Gạo Sikhye',
    description = 'Nước gạo Hàn Quốc nấu từ gạo ngọt, mạch nha lúa mạch và đường, dùng lạnh.',
    metadata = '{"nameVi":"Nước Gạo Sikhye","nameEn":"Korean Sweet Rice Punch","descriptionVi":"Nước gạo Hàn Quốc nấu từ gạo ngọt, mạch nha lúa mạch và đường, dùng lạnh.","descriptionEn":"Chilled Korean sweet rice punch brewed with malted barley and sugar.","ingredients":["sweet rice","barley malt","sugar","pine nuts"],"allergens":["gluten","tree nut"],"dietaryTags":["vegan","vegetarian","dairy-free"],"cuisineType":"korean","mealTypes":["snack","dessert"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = 'nuoc gao sikhye korean sweet rice punch nuoc gao han quoc nau tu gao ngot, mach nha lua mach va duong, dung lanh. chilled korean sweet rice punch brewed with malted barley and sugar. sweet rice barley malt sugar pine nuts gluten tree nut vegan vegetarian dairy-free korean snack dessert'
WHERE CAST(id AS VARCHAR) LIKE '350000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'korean');

UPDATE menu_items
SET name = 'Matcha Latte',
    description = 'Trà xanh matcha Nhật đánh mịn cùng sữa tươi nóng hoặc đá.',
    metadata = '{"nameVi":"Matcha Latte","nameEn":"Japanese Matcha Latte","descriptionVi":"Trà xanh matcha Nhật đánh mịn cùng sữa tươi nóng hoặc đá.","descriptionEn":"Japanese matcha green tea whisked smooth with fresh milk, served hot or iced.","ingredients":["matcha green tea","whole milk"],"allergens":["dairy"],"dietaryTags":["vegetarian","gluten-free"],"cuisineType":"japanese","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 cup","seasonSuitability":["hot","cold"]}',
    search_text = 'matcha latte japanese matcha latte tra xanh matcha nhat danh min cung sua tuoi nong hoac da. japanese matcha green tea whisked smooth with fresh milk, served hot or iced. matcha green tea whole milk dairy vegetarian gluten-free japanese breakfast snack'
WHERE CAST(id AS VARCHAR) LIKE '350000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'japanese');

UPDATE menu_items
SET name = 'Espresso Macchiato',
    description = 'Espresso Ý đậm vị với một lớp bọt sữa tươi mỏng.',
    metadata = '{"nameVi":"Espresso Macchiato","nameEn":"Espresso Macchiato","descriptionVi":"Espresso Ý đậm vị với một lớp bọt sữa tươi mỏng.","descriptionEn":"A bold Italian espresso marked with a small cap of steamed milk foam.","ingredients":["espresso coffee","whole milk"],"allergens":["dairy"],"dietaryTags":["vegetarian","gluten-free"],"cuisineType":"italian","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 cup","seasonSuitability":["cold","all-season"]}',
    search_text = 'espresso macchiato a bold italian espresso marked with a small cap of steamed milk foam. espresso coffee whole milk dairy vegetarian gluten-free italian breakfast snack'
WHERE CAST(id AS VARCHAR) LIKE '350000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'italian');

UPDATE menu_items
SET name = 'Sữa Đậu Nành',
    description = 'Sữa đậu nành nấu từ hạt đậu nành xay và nước, dùng nóng hoặc lạnh.',
    metadata = '{"nameVi":"Sữa Đậu Nành","nameEn":"Soy Milk","descriptionVi":"Sữa đậu nành nấu từ hạt đậu nành xay và nước, dùng nóng hoặc lạnh.","descriptionEn":"Fresh soy milk made by cooking ground soybeans with water, served hot or chilled.","ingredients":["soybeans","water"],"allergens":["soy"],"dietaryTags":["vegan","vegetarian","gluten-free","dairy-free"],"cuisineType":"chinese","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["cold","hot","all-season"]}',
    search_text = 'sua dau nanh soy milk sua dau nanh nau tu hat dau nanh xay va nuoc, dung nong hoac lanh. fresh soy milk made by cooking ground soybeans with water, served hot or chilled. soybeans water soy vegan vegetarian gluten-free dairy-free chinese breakfast snack'
WHERE CAST(id AS VARCHAR) LIKE '350000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'chinese');

UPDATE menu_items
SET name = 'Mango Lassi',
    description = 'Thức uống Ấn Độ xay từ xoài chín, sữa chua và sữa tươi.',
    metadata = '{"nameVi":"Mango Lassi","nameEn":"Mango Lassi","descriptionVi":"Thức uống Ấn Độ xay từ xoài chín, sữa chua và sữa tươi.","descriptionEn":"A blended Indian yogurt drink made with ripe mango and fresh milk.","ingredients":["mango","yogurt","whole milk","sugar","cardamom"],"allergens":["dairy"],"dietaryTags":["vegetarian","gluten-free"],"cuisineType":"indian","mealTypes":["lunch","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = 'mango lassi a blended indian yogurt drink made with ripe mango and fresh milk. mango yogurt whole milk sugar cardamom dairy vegetarian gluten-free indian lunch snack'
WHERE CAST(id AS VARCHAR) LIKE '350000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'indian');

UPDATE menu_items
SET name = 'Milkshake Chocolate',
    description = 'Kem vani xay cùng sữa tươi và sốt chocolate.',
    metadata = '{"nameVi":"Milkshake Chocolate","nameEn":"Chocolate Milkshake","descriptionVi":"Kem vani xay cùng sữa tươi và sốt chocolate.","descriptionEn":"Vanilla ice cream blended with fresh milk and chocolate sauce.","ingredients":["vanilla ice cream","whole milk","chocolate sauce"],"allergens":["dairy","soy"],"dietaryTags":["vegetarian","gluten-free"],"cuisineType":"burgers","mealTypes":["snack","dessert"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = 'milkshake chocolate chocolate milkshake kem vani xay cung sua tuoi va sot chocolate. vanilla ice cream blended with fresh milk and chocolate sauce. vanilla ice cream whole milk chocolate sauce dairy soy vegetarian gluten-free burgers snack dessert'
WHERE CAST(id AS VARCHAR) LIKE '350000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'burgers');

UPDATE menu_items
SET name = 'Sinh Tố Chuối Sữa Chua',
    description = 'Sinh tố xay từ chuối chín, sữa chua không đường và mật ong.',
    metadata = '{"nameVi":"Sinh Tố Chuối Sữa Chua","nameEn":"Banana Yogurt Smoothie","descriptionVi":"Sinh tố xay từ chuối chín, sữa chua không đường và mật ong.","descriptionEn":"A smoothie blended from ripe banana, plain yogurt and honey.","ingredients":["banana","plain yogurt","honey"],"allergens":["dairy"],"dietaryTags":["vegetarian","gluten-free"],"cuisineType":"healthy","mealTypes":["breakfast","snack"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = 'sinh to chuoi sua chua banana yogurt smoothie sinh to xay tu chuoi chin, sua chua khong duong va mat ong. a smoothie blended from ripe banana, plain yogurt and honey. banana plain yogurt honey dairy vegetarian gluten-free healthy breakfast snack'
WHERE CAST(id AS VARCHAR) LIKE '350000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'healthy');

UPDATE menu_items
SET name = 'Chè Thái Trái Cây',
    description = 'Chè trái cây kiểu Thái với mít, thạch, nước cốt dừa và sữa đặc.',
    metadata = '{"nameVi":"Chè Thái Trái Cây","nameEn":"Thai Fruit and Coconut Dessert","descriptionVi":"Chè trái cây kiểu Thái với mít, thạch, nước cốt dừa và sữa đặc.","descriptionEn":"Thai-style fruit dessert with jackfruit, jelly, coconut milk and condensed milk.","ingredients":["jackfruit","longan","jelly","coconut milk","condensed milk","crushed ice"],"allergens":["dairy"],"dietaryTags":["vegetarian","gluten-free"],"cuisineType":"desserts","mealTypes":["snack","dessert"],"spicyLevel":0,"servingSize":"1 glass","seasonSuitability":["hot","sunny"]}',
    search_text = 'che thai trai cay thai fruit and coconut dessert che trai cay kieu thai voi mit, thach, nuoc cot dua va sua dac. thai-style fruit dessert with jackfruit, jelly, coconut milk and condensed milk. jackfruit longan jelly coconut milk condensed milk crushed ice dairy vegetarian gluten-free desserts snack dessert'
WHERE CAST(id AS VARCHAR) LIKE '350000%'
  AND restaurant_id IN (SELECT id FROM restaurants WHERE lower(cuisine_type) = 'desserts');

-- SQL seed updates do not publish application catalog-change events. Remove only the
-- vectors for this seeded set so stale embeddings cannot be retrieved; the next catalog
-- rebuild will recreate them from the corrected menu and restaurant context.
DELETE FROM ai_catalog_chunks
WHERE restaurant_id IN (
    SELECT id FROM restaurants WHERE CAST(id AS VARCHAR) LIKE '200000%'
);
