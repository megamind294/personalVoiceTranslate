#pragma once
#include <unordered_map>
#include <sstream>
#include <fstream>
#include <vector>

// Subword BPE 0.2. Merge all non-overlapping occurrences in rank order.
class Bpe {
    std::unordered_map<std::string,int> ranks;
public:
    bool load(const std::string& path){
        std::ifstream file(path);
        std::string line;
        if(!getline(file,line)) return false;
        while(getline(file,line)) ranks.emplace(line,ranks.size());
        return !ranks.empty();
    }
    bool enabled() const { return !ranks.empty(); }
    std::vector<std::string> encode(const std::string& text) const {
        using namespace std;
        string spaced;
        for(unsigned char c:text){
            if(c=='\'') spaced+=" &apos;";
            else if(c=='"') spaced+=" &quot; ";
            else if(c=='&') spaced+=" &amp; ";
            else if(c<128 && ispunct(c) && c!='-') spaced+=" "+string(1,c)+" ";
            else spaced+=c;
        }
        istringstream input(spaced);
        vector<string> result;
        string word;
        while(input>>word){
            vector<string> parts;
            for(unsigned char c:word){
                if(parts.empty() || (c&192)!=128) parts.emplace_back();
                parts.back()+=c;
            }
            parts.back()+="</w>";
            while(parts.size()>1){
                int best=INT_MAX;
                string pair;
                for(size_t i=1;i<parts.size();i++){
                    auto rank=ranks.find(parts[i-1]+" "+parts[i]);
                    if(rank!=ranks.end() && rank->second<best){
                        best=rank->second;
                        pair=rank->first;
                    }
                }
                if(pair.empty()) break;
                for(size_t i=1;i<parts.size();i++){
                    if(parts[i-1]+" "+parts[i]==pair){
                        parts[i-1]+=parts[i];
                        parts.erase(parts.begin()+i);
                    }
                }
            }
            parts.back().resize(parts.back().size()-4);
            for(size_t i=0;i<parts.size();i++) result.push_back(parts[i]+(i+1==parts.size()?"":"@@"));
        }
        return result;
    }
    std::string decode(const std::vector<std::string>& tokens) const {
        std::string out;
        bool space=false;
        for(auto t:tokens){
            if(space && t.find_first_of(",.!?;:)")!=0) out+=" ";
            space=t.size()<2 || t.substr(t.size()-2)!="@@";
            if(!space) t.resize(t.size()-2);
            if(t=="&apos;") t="'";
            if(t=="&quot;") t="\"";
            if(t=="&amp;") t="&";
            out+=t;
        }
        return out;
    }
};
