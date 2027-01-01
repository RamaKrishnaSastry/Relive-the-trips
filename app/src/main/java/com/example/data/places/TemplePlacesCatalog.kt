package com.example.data.places

import kotlin.math.abs

data class TempleLookupPlace(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val cityState: String,
    val deity: String,
    val architecture: String,
    val nearbyFood: String,
    val aliases: List<String> = emptyList(),
    val defaultCategories: List<String> = listOf("cat_temples", "cat_pilgrimage")
)

object TemplePlacesCatalog {

    val FAMOUS_TEMPLES = listOf(
        TempleLookupPlace(
            name = "Brihadeeswarar Temple",
            latitude = 10.7828,
            longitude = 79.1318,
            cityState = "Thanjavur, Tamil Nadu",
            deity = "Lord Shiva (Peruvudaiyar)",
            architecture = "Chola Granite Dravidian",
            nearbyFood = "Thanjavur Ashoka Halwa, Filter Coffee",
            aliases = listOf("Big Temple", "Peruvudaiyar Kovil", "Tanjore", "Brihadisvara")
        ),
        TempleLookupPlace(
            name = "Meenakshi Amman Temple",
            latitude = 9.9195,
            longitude = 78.1193,
            cityState = "Madurai, Tamil Nadu",
            deity = "Goddess Meenakshi & Lord Sundareswarar",
            architecture = "Nayaka Dravidian Towers",
            nearbyFood = "Madurai Jigarthanda, Bun Parotta",
            aliases = listOf("Meenakshi Sundareswarar", "Madurai Temple")
        ),
        TempleLookupPlace(
            name = "Kedarnath Temple",
            latitude = 30.7352,
            longitude = 79.0669,
            cityState = "Rudraprayag, Uttarakhand",
            deity = "Lord Shiva (Kedarnath Jyotirlinga)",
            architecture = "Katyuri Himalayan Stone",
            nearbyFood = "Garhwali Mandua Roti, Chai",
            aliases = listOf("Char Dham", "Jyotirlinga")
        ),
        TempleLookupPlace(
            name = "Kashi Vishwanath Temple",
            latitude = 25.3109,
            longitude = 83.0107,
            cityState = "Varanasi, Uttar Pradesh",
            deity = "Lord Shiva (Vishveshwara)",
            architecture = "Nagara Spire Architecture",
            nearbyFood = "Banarasi Kachori Jalebi, Malaiyo",
            aliases = listOf("Benares", "Banaras", "Viswanath", "Jyotirlinga")
        ),
        TempleLookupPlace(
            name = "Tirumala Venkateswara Temple",
            latitude = 13.6833,
            longitude = 79.3472,
            cityState = "Tirupati, Andhra Pradesh",
            deity = "Lord Venkateswara (Balaji)",
            architecture = "Dravidian Ananda Nilayam",
            nearbyFood = "Tirupati Laddu Prasadam",
            aliases = listOf("Tirupati Balaji", "TTD", "Tirumala", "Srinivasa", "Govinda")
        ),
        TempleLookupPlace(
            name = "Ramanathaswamy Temple",
            latitude = 9.2881,
            longitude = 79.3174,
            cityState = "Rameswaram, Tamil Nadu",
            deity = "Lord Shiva (Ramanathaswamy)",
            architecture = "Dravidian Longest Temple Corridor",
            nearbyFood = "Rameswaram Meals & Filter Coffee",
            aliases = listOf("Rameshwaram", "Jyotirlinga", "Char Dham")
        ),
        TempleLookupPlace(
            name = "Golden Temple (Harmandir Sahib)",
            latitude = 31.6200,
            longitude = 74.8765,
            cityState = "Amritsar, Punjab",
            deity = "Adi Granth (Holy Sikh Shrine)",
            architecture = "Sikh Gilded Marble Architecture",
            nearbyFood = "Guru ka Langar, Amritsari Kulcha",
            aliases = listOf("Sri Harmandir Sahib", "Darbar Sahib", "Gurdwara")
        ),
        TempleLookupPlace(
            name = "Jagannath Temple",
            latitude = 19.8049,
            longitude = 85.8179,
            cityState = "Puri, Odisha",
            deity = "Lord Jagannath, Balabhadra, Subhadra",
            architecture = "Kalinga Architecture",
            nearbyFood = "Mahaprasad, Khaja of Puri",
            aliases = listOf("Puri Jagannath", "Char Dham", "Shree Jagannatha")
        ),
        TempleLookupPlace(
            name = "Somnath Temple",
            latitude = 20.8880,
            longitude = 70.4013,
            cityState = "Veraval, Gujarat",
            deity = "Lord Shiva (First Jyotirlinga)",
            architecture = "Chalukya Nagara Architecture",
            nearbyFood = "Gujarati Thali, Kathiyawadi Khichdi",
            aliases = listOf("Prabhas Patan", "Jyotirlinga")
        ),
        TempleLookupPlace(
            name = "Badrinath Temple",
            latitude = 30.7433,
            longitude = 79.4938,
            cityState = "Chamoli, Uttarakhand",
            deity = "Lord Badrinarayan (Vishnu)",
            architecture = "Traditional Himalayan Wood & Stone",
            nearbyFood = "Pahadi Dal, Fresh Apple Halwa",
            aliases = listOf("Badrinarayan", "Char Dham")
        ),
        TempleLookupPlace(
            name = "Shore Temple",
            latitude = 12.6163,
            longitude = 80.1983,
            cityState = "Mahabalipuram, Tamil Nadu",
            deity = "Lord Shiva & Lord Vishnu",
            architecture = "Pallava Rock-Cut Architecture",
            nearbyFood = "Coastal South Indian Thali",
            aliases = listOf("Mamallapuram", "Pallava")
        ),
        TempleLookupPlace(
            name = "Konark Sun Temple",
            latitude = 19.8876,
            longitude = 86.0945,
            cityState = "Konark, Odisha",
            deity = "Surya Dev (Sun God)",
            architecture = "Kalinga Chariot Architecture",
            nearbyFood = "Odia Chenna Poda",
            aliases = listOf("Black Pagoda", "Surya Mandir")
        ),
        TempleLookupPlace(
            name = "Sri Padmanabhaswamy Temple",
            latitude = 8.4828,
            longitude = 76.9436,
            cityState = "Thiruvananthapuram, Kerala",
            deity = "Lord Anantha Padmanabha (Vishnu)",
            architecture = "Kerala & Dravidian Fusion",
            nearbyFood = "Kerala Sadya, Boli & Payasam",
            aliases = listOf("Trivandrum", "Padmanabha")
        ),
        TempleLookupPlace(
            name = "Mahakaleshwar Temple",
            latitude = 23.1827,
            longitude = 75.7682,
            cityState = "Ujjain, Madhya Pradesh",
            deity = "Lord Shiva (Dakshinamurti Jyotirlinga)",
            architecture = "Maratha & Bhumija Nagara",
            nearbyFood = "Ujjain Poha Jalebi, Rabdi",
            aliases = listOf("Mahakal", "Ujjain Jyotirlinga")
        ),
        TempleLookupPlace(
            name = "Virupaksha Temple",
            latitude = 15.3350,
            longitude = 76.4600,
            cityState = "Hampi, Karnataka",
            deity = "Lord Shiva (Virupaksha)",
            architecture = "Vijayanagara Dravidian",
            nearbyFood = "Hampi Thali, Ragi Mudde",
            aliases = listOf("Pampapathi", "Hampi Temple")
        ),
        TempleLookupPlace(
            name = "Chennakeshava Temple",
            latitude = 13.1624,
            longitude = 75.8596,
            cityState = "Belur, Karnataka",
            deity = "Lord Chennakeshava (Vishnu)",
            architecture = "Hoysala Star-Shaped Soapstone",
            nearbyFood = "Malnad Benne Dosa",
            aliases = listOf("Belur Temple", "Vijayanarayana")
        ),
        TempleLookupPlace(
            name = "Hoysaleswara Temple",
            latitude = 13.2133,
            longitude = 75.9942,
            cityState = "Halebidu, Karnataka",
            deity = "Lord Shiva (Hoysaleswara)",
            architecture = "Hoysala Soapstone Twin Shrine",
            nearbyFood = "Hassan Akki Roti, Filter Coffee",
            aliases = listOf("Halebid", "Halebidu Temple")
        ),
        TempleLookupPlace(
            name = "Sri Krishna Matha",
            latitude = 13.3409,
            longitude = 74.7519,
            cityState = "Udupi, Karnataka",
            deity = "Lord Bala Krishna",
            architecture = "Tulu Nadu Timber & Copper Roof",
            nearbyFood = "Udupi Temple Bhojana, Neer Dosa, Goli Baje",
            aliases = listOf("Udupi Krishna Temple", "Udupi Mutt", "Udupi Matha")
        ),
        TempleLookupPlace(
            name = "Kukke Subramanya Temple",
            latitude = 12.6642,
            longitude = 75.6152,
            cityState = "Subramanya, Karnataka",
            deity = "Lord Subramanya (Kartikeya)",
            architecture = "Malnad & Tulu Temple Architecture",
            nearbyFood = "Temple Prasada Meals, Filter Coffee",
            aliases = listOf("Kukke Sri Subrahmanya", "Subrahmanya")
        ),
        TempleLookupPlace(
            name = "Dharmasthala Manjunatha Temple",
            latitude = 12.9522,
            longitude = 75.3834,
            cityState = "Dharmasthala, Karnataka",
            deity = "Lord Manjunatha (Shiva)",
            architecture = "Tulu Nadu Dravidian Architecture",
            nearbyFood = "Annapoorna Temple Annadana Meals",
            aliases = listOf("Sri Kshetra Dharmasthala", "Manjunatheswara")
        ),
        TempleLookupPlace(
            name = "Kollur Mookambika Temple",
            latitude = 13.8641,
            longitude = 74.8126,
            cityState = "Kollur, Karnataka",
            deity = "Goddess Mookambika (Adi Shakti)",
            architecture = "Malnad Gold-Crested Sanctum",
            nearbyFood = "Kashaya Prasadam, Mangalore Buns",
            aliases = listOf("Mookambika", "Kodachadri")
        ),
        TempleLookupPlace(
            name = "Sringeri Sharadamba Temple",
            latitude = 13.4162,
            longitude = 75.2528,
            cityState = "Sringeri, Karnataka",
            deity = "Goddess Sharadamba (Saraswati)",
            architecture = "Hoysala & Vijayanagara Dravidian",
            nearbyFood = "Sringeri Temple Bhojana, Malnad Coffee",
            aliases = listOf("Shringeri", "Sharada Peetham", "Vidyashankara")
        ),
        TempleLookupPlace(
            name = "Mahabaleshwar Temple, Gokarna",
            latitude = 14.5425,
            longitude = 74.3168,
            cityState = "Gokarna, Karnataka",
            deity = "Lord Shiva (Atmalinga)",
            architecture = "Coastal Dravidian Granite",
            nearbyFood = "Gokarna Gadbad, Coastal Veg Thali",
            aliases = listOf("Gokarna Temple", "Atmalinga")
        ),
        TempleLookupPlace(
            name = "Murudeshwar Temple",
            latitude = 14.0942,
            longitude = 74.4849,
            cityState = "Murdeshwar, Karnataka",
            deity = "Lord Shiva (Mridesa)",
            architecture = "Modern Chalukya 20-Story Raja Gopura",
            nearbyFood = "Coastal Karnataka Meals",
            aliases = listOf("Murdeshwar", "Kanduka Hill")
        ),
        TempleLookupPlace(
            name = "Kateel Durgaparameshwari Temple",
            latitude = 13.0472,
            longitude = 74.8686,
            cityState = "Kateel, Karnataka",
            deity = "Goddess Durgaparameshwari",
            architecture = "River-Island Tulu Temple Architecture",
            nearbyFood = "Kateel Temple Prasada Meals",
            aliases = listOf("Katteel", "Durga Parameshwari", "Nandini River")
        ),
        TempleLookupPlace(
            name = "Chamundeshwari Temple",
            latitude = 12.2725,
            longitude = 76.6708,
            cityState = "Mysuru, Karnataka",
            deity = "Goddess Chamundeshwari",
            architecture = "Dravidian 7-Tiered Gopuram",
            nearbyFood = "Mysore Pak, Mysore Masala Dosa",
            aliases = listOf("Chamundi Hills", "Mysore Temple")
        ),
        TempleLookupPlace(
            name = "Srirangam Ranganathaswamy Temple",
            latitude = 10.8624,
            longitude = 78.6901,
            cityState = "Tiruchirappalli, Tamil Nadu",
            deity = "Lord Ranganatha (Reclining Vishnu)",
            architecture = "Dravidian 21 Gopurams Island Temple",
            nearbyFood = "Srirangam Puliyodharai, Halwa",
            aliases = listOf("Trichy", "Thiruvarangam")
        ),
        TempleLookupPlace(
            name = "Kapaleeshwarar Temple",
            latitude = 13.0338,
            longitude = 80.2699,
            cityState = "Mylapore, Chennai, Tamil Nadu",
            deity = "Lord Shiva & Karpagambal",
            architecture = "Classic Dravidian Tank Temple",
            nearbyFood = "Mylapore Filter Coffee, Pongal Vada",
            aliases = listOf("Kapaleswarar", "Mylapore Temple")
        ),
        TempleLookupPlace(
            name = "Arunachaleswarar Temple",
            latitude = 12.2319,
            longitude = 79.0677,
            cityState = "Tiruvannamalai, Tamil Nadu",
            deity = "Lord Shiva (Annamalaiyar)",
            architecture = "Massive Dravidian Pancha Bhoota Sthalam",
            nearbyFood = "Tiruvannamalai Meals, Sukku Malli Coffee",
            aliases = listOf("Annamalaiyar", "Thiruvannamalai", "Girivalam")
        ),
        TempleLookupPlace(
            name = "Nataraja Temple, Chidambaram",
            latitude = 11.3993,
            longitude = 79.6936,
            cityState = "Chidambaram, Tamil Nadu",
            deity = "Lord Shiva (Cosmic Dancer Nataraja)",
            architecture = "Chola Golden Hall Dravidian",
            nearbyFood = "Chidambaram Gothsu, Brinjal Curry",
            aliases = listOf("Thillai Nataraja", "Pancha Bhoota")
        ),
        TempleLookupPlace(
            name = "Dhandayuthapani Swamy Temple",
            latitude = 10.4404,
            longitude = 77.5210,
            cityState = "Palani, Tamil Nadu",
            deity = "Lord Murugan",
            architecture = "Dravidian Hilltop Shrine",
            nearbyFood = "Palani Panchamirtham",
            aliases = listOf("Palani Murugan Temple", "Arupadaiveedu")
        ),
        TempleLookupPlace(
            name = "Ekambareswarar Temple",
            latitude = 12.8476,
            longitude = 79.6997,
            cityState = "Kanchipuram, Tamil Nadu",
            deity = "Lord Shiva (Prithvi Lingam)",
            architecture = "Pallava & Vijayanagara 59m Gopuram",
            nearbyFood = "Kanchipuram Idli",
            aliases = listOf("Kanchi", "Ekambaranathar")
        ),
        TempleLookupPlace(
            name = "Kamakshi Amman Temple",
            latitude = 12.8406,
            longitude = 79.7031,
            cityState = "Kanchipuram, Tamil Nadu",
            deity = "Goddess Kamakshi (Shakti Peeth)",
            architecture = "Dravidian Golden Vimanam",
            nearbyFood = "Kanchipuram Pepper Idli",
            aliases = listOf("Kanchi Kamakshi")
        ),
        TempleLookupPlace(
            name = "Tiruchendur Murugan Temple",
            latitude = 8.4958,
            longitude = 78.1292,
            cityState = "Thoothukudi, Tamil Nadu",
            deity = "Lord Murugan (Senthil Andavar)",
            architecture = "Seashore Dravidian Architecture",
            nearbyFood = "Tirunelveli Halwa, Panangalkandu Milk",
            aliases = listOf("Thiruchendur", "Subramaniya Swamy")
        ),
        TempleLookupPlace(
            name = "Guruvayur Sri Krishna Temple",
            latitude = 10.5944,
            longitude = 76.0391,
            cityState = "Guruvayur, Kerala",
            deity = "Lord Guruvayurappan (Vishnu/Krishna)",
            architecture = "Traditional Kerala Nalukettu Stone & Copper",
            nearbyFood = "Palpayasam, Kerala Sadya",
            aliases = listOf("Guruvayoor", "Bhuloka Vaikunta")
        ),
        TempleLookupPlace(
            name = "Sabarimala Sree Dharma Sastha Temple",
            latitude = 9.4342,
            longitude = 77.0815,
            cityState = "Pathanamthitta, Kerala",
            deity = "Lord Ayyappa",
            architecture = "Forest Hilltop Kerala Shrine",
            nearbyFood = "Aravana Payasam, Appam",
            aliases = listOf("Ayyappan Temple", "Pathinettam Padi")
        ),
        TempleLookupPlace(
            name = "Vadakkunnathan Temple",
            latitude = 10.5243,
            longitude = 76.2143,
            cityState = "Thrissur, Kerala",
            deity = "Lord Shiva (Vadakkunnathan)",
            architecture = "UNESCO Kerala Koothambalam Wood Architecture",
            nearbyFood = "Thrissur Vellayappam",
            aliases = listOf("Thrissur Pooram", "Shiva Temple")
        ),
        TempleLookupPlace(
            name = "Srisailam Mallikarjuna Temple",
            latitude = 16.0736,
            longitude = 78.8685,
            cityState = "Nandyal, Andhra Pradesh",
            deity = "Lord Mallikarjuna & Bhramaramba Devi",
            architecture = "Vijayanagara & Kakatiya Jyotirlinga",
            nearbyFood = "Andhra Temple Pulihora, Laddu",
            aliases = listOf("Srishailam", "Jyotirlinga", "Shakti Peeth")
        ),
        TempleLookupPlace(
            name = "Kanaka Durga Temple",
            latitude = 16.5152,
            longitude = 80.6056,
            cityState = "Vijayawada, Andhra Pradesh",
            deity = "Goddess Kanaka Durga",
            architecture = "Indrakeeladri Hilltop Dravidian",
            nearbyFood = "Vijayawada Punugulu, Pootharekulu",
            aliases = listOf("Durga Malleswara", "Indrakeeladri")
        ),
        TempleLookupPlace(
            name = "Yadadri Sri Lakshmi Narasimha Temple",
            latitude = 17.5880,
            longitude = 78.9437,
            cityState = "Yadagirigutta, Telangana",
            deity = "Lord Lakshmi Narasimha Swamy",
            architecture = "Krishna Shila Black Granite Dravidian",
            nearbyFood = "Temple Laddu, Telangana Sarvapindi",
            aliases = listOf("Yadagirigutta", "Narasimha")
        ),
        TempleLookupPlace(
            name = "Siddhivinayak Temple",
            latitude = 19.0170,
            longitude = 72.8304,
            cityState = "Prabhadevi, Mumbai, Maharashtra",
            deity = "Lord Ganesha (Siddhivinayak)",
            architecture = "Contemporary Gold-Plated Inner Sanctum",
            nearbyFood = "Modak Prasadam, Vada Pav",
            aliases = listOf("Ganpati", "Mumbai Siddhivinayak")
        ),
        TempleLookupPlace(
            name = "Shirdi Sai Baba Samadhi Mandir",
            latitude = 19.7669,
            longitude = 74.4770,
            cityState = "Shirdi, Maharashtra",
            deity = "Sri Sai Baba",
            architecture = "Marathi Marble & Modern Sanctum",
            nearbyFood = "Prasadalaya Meals, Udi Prasad",
            aliases = listOf("Saibaba", "Sai Mandir")
        ),
        TempleLookupPlace(
            name = "Trimbakeshwar Shiva Temple",
            latitude = 19.9322,
            longitude = 73.5308,
            cityState = "Trimbak, Nashik, Maharashtra",
            deity = "Lord Shiva (Trimbakeshwar Jyotirlinga)",
            architecture = "Hemadpanthi Black Stone Architecture",
            nearbyFood = "Nashik Misal Pav",
            aliases = listOf("Tryambakeshwar", "Jyotirlinga")
        ),
        TempleLookupPlace(
            name = "Kailasa Temple (Ellora)",
            latitude = 20.0238,
            longitude = 75.1790,
            cityState = "Ellora, Maharashtra",
            deity = "Lord Shiva",
            architecture = "Rashtrakuta Monolithic Rock-Cut Temple",
            nearbyFood = "Maharashtrian Pithla Bhakri",
            aliases = listOf("Ellora Cave 16", "Kailasanatha")
        ),
        TempleLookupPlace(
            name = "Dwarkadhish Temple",
            latitude = 22.2376,
            longitude = 68.9674,
            cityState = "Dwarka, Gujarat",
            deity = "Lord Krishna (Dwarkadhish)",
            architecture = "Chalukya 5-Story Limestone Spire",
            nearbyFood = "Gujarati Farsan, Panchamrit",
            aliases = listOf("Jagat Mandir", "Char Dham")
        ),
        TempleLookupPlace(
            name = "Omkareshwar Temple",
            latitude = 22.2455,
            longitude = 76.1506,
            cityState = "Khandwa, Madhya Pradesh",
            deity = "Lord Shiva (Omkareshwar Jyotirlinga)",
            architecture = "Narmada Island Nagara Architecture",
            nearbyFood = "MP Dal Bafla, Peda",
            aliases = listOf("Mandhata", "Jyotirlinga")
        ),
        TempleLookupPlace(
            name = "Shri Ram Janmabhoomi Mandir",
            latitude = 26.7956,
            longitude = 82.1944,
            cityState = "Ayodhya, Uttar Pradesh",
            deity = "Lord Ram Lalla",
            architecture = "Nagara Pink Sandstone Architecture",
            nearbyFood = "Ayodhya Besan Laddu, Peda",
            aliases = listOf("Ayodhya Ram Mandir", "Ram Janmabhumi")
        ),
        TempleLookupPlace(
            name = "Banke Bihari Temple",
            latitude = 27.5804,
            longitude = 77.6908,
            cityState = "Vrindavan, Uttar Pradesh",
            deity = "Lord Krishna (Banke Bihari)",
            architecture = "Rajasthani Haveli Style",
            nearbyFood = "Mathura Peda, Makhan Mishri, Lassi",
            aliases = listOf("Vrindavan", "Krishna Temple")
        ),
        TempleLookupPlace(
            name = "Vaishno Devi Temple",
            latitude = 33.0308,
            longitude = 74.9490,
            cityState = "Katra, Jammu & Kashmir",
            deity = "Mata Vaishno Devi (Mahakali, Mahalakshmi, Mahasaraswati)",
            architecture = "Holy Trikuta Mountain Cave",
            nearbyFood = "Katra Rajma Chawal, Dry Fruits",
            aliases = listOf("Bhawan", "Trikuta")
        ),
        TempleLookupPlace(
            name = "Kamakhya Temple",
            latitude = 26.1664,
            longitude = 91.7054,
            cityState = "Guwahati, Assam",
            deity = "Maa Kamakhya (Shakti Peeth)",
            architecture = "Nilachal Beehive Hybrid Style",
            nearbyFood = "Assamese Kheer, Pitha",
            aliases = listOf("Nilachal Hill", "Shakti Peeth")
        ),
        TempleLookupPlace(
            name = "Lingaraj Temple",
            latitude = 20.2382,
            longitude = 85.8338,
            cityState = "Bhubaneswar, Odisha",
            deity = "Lord Harihara (Shiva & Vishnu)",
            architecture = "Kalinga Deula Architecture",
            nearbyFood = "Odia Dalma, Khichdi Bhog",
            aliases = listOf("Lingaraja")
        ),
        TempleLookupPlace(
            name = "Dakshineswar Kali Temple",
            latitude = 22.6549,
            longitude = 88.3575,
            cityState = "Kolkata, West Bengal",
            deity = "Goddess Bhavatarini (Kali)",
            architecture = "Navaratna Nine-Spired Bengal Style",
            nearbyFood = "Bengali Bhog Khichuri, Mishti Doi",
            aliases = listOf("Ramakrishna", "Kali Mandir")
        ),
        TempleLookupPlace(
            name = "Swaminarayan Akshardham",
            latitude = 28.6127,
            longitude = 77.2773,
            cityState = "New Delhi, Delhi",
            deity = "Bhagwan Swaminarayan",
            architecture = "Rajasthani Pink Sandstone & Carrara Marble",
            nearbyFood = "Premvati Vegetarian Food Court",
            aliases = listOf("Akshardham Temple Delhi")
        ),
        TempleLookupPlace(
            name = "Pashupatinath Temple",
            latitude = 27.7104,
            longitude = 85.3487,
            cityState = "Kathmandu, Nepal",
            deity = "Lord Pashupatinath (Shiva)",
            architecture = "Nepalese Pagoda Tiered Style",
            nearbyFood = "Newari Thali, Sel Roti",
            aliases = listOf("Bagmati", "Nepal Temple")
        ),
        TempleLookupPlace(
            name = "Angkor Wat",
            latitude = 13.4125,
            longitude = 103.8670,
            cityState = "Siem Reap, Cambodia",
            deity = "Lord Vishnu / Mount Meru",
            architecture = "Khmer Temple Mountain",
            nearbyFood = "Cambodian Coconut Curry",
            aliases = listOf("Angkor", "Cambodia")
        ),
        TempleLookupPlace(
            name = "Batu Caves Sri Subramaniar Swamy Temple",
            latitude = 3.2379,
            longitude = 101.6840,
            cityState = "Gombak, Selangor, Malaysia",
            deity = "Lord Murugan",
            architecture = "Limestone Cave & Dravidian Gopuram",
            nearbyFood = "Malaysian Banana Leaf Meal, Teh Tarik",
            aliases = listOf("Batu Caves", "Murugan Malaysia")
        ),
        TempleLookupPlace(
            name = "Prambanan Temple",
            latitude = -7.7520,
            longitude = 110.4915,
            cityState = "Yogyakarta, Indonesia",
            deity = "Trimurti (Brahma, Vishnu, Shiva)",
            architecture = "Javanese Hindu Spire Compound",
            nearbyFood = "Javanese Gudeg, Nasi Goreng",
            aliases = listOf("Rara Jonggrang", "Java")
        )
    )

    fun findMatch(name: String, latitude: Double, longitude: Double): TempleLookupPlace? {
        val normName = name.trim().lowercase()
        return FAMOUS_TEMPLES.firstOrNull { temple ->
            (abs(temple.latitude - latitude) < 0.02 && abs(temple.longitude - longitude) < 0.02) ||
                temple.name.equals(normName, ignoreCase = true)
        }
    }

    fun searchTemples(query: String): List<TempleLookupPlace> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return FAMOUS_TEMPLES.take(6)
        return FAMOUS_TEMPLES.filter {
            it.name.lowercase().contains(q) ||
                it.cityState.lowercase().contains(q) ||
                it.deity.lowercase().contains(q) ||
                it.aliases.any { alias -> alias.lowercase().contains(q) }
        }
    }
}
